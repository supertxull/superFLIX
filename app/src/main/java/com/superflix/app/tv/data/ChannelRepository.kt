package com.superflix.app.tv.data

import android.content.Context
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.superflix.app.tv.App
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.io.File

/**
 * Descarga y fusiona todas las listas de canales (TDTChannels, Pluto TV, Samsung TV Plus, Plex, iptv-org
 * y las listas propias del usuario). Los canales repetidos se unen en uno solo con varias emisiones de
 * reserva: si una falla, el reproductor salta a la siguiente.
 */
class ChannelRepository(private val ctx: Context) {
    companion object {
        const val REMOTE_CONFIG = "https://raw.githubusercontent.com/supertxull/superTV/main/config/sources.json"
        private const val MAX_AGE = 6 * 3600_000L
    }

    var channels by mutableStateOf<List<Channel>>(emptyList()); private set
    var sources by mutableStateOf<List<Source>>(emptyList()); private set
    var radioSources by mutableStateOf<List<Source>>(emptyList()); private set
    var radioGenres by mutableStateOf<List<String>>(emptyList()); private set
    var status by mutableStateOf<Map<String, SourceStatus>>(emptyMap()); private set
    var loading by mutableStateOf(false); private set
    var epgUrls: List<String> = emptyList(); private set

    private val dir = File(ctx.filesDir, "lists").apply { mkdirs() }
    private val configFile = File(ctx.filesDir, "sources.json")

    val byId: Map<String, Channel> get() = channels.associateBy { it.id }

    // Listas precalculadas: solo se recalculan cuando cambian los canales o las preferencias que las afectan,
    // no con cada pulsación del mando.
    private val visibleState = androidx.compose.runtime.derivedStateOf {
        val p = App.prefs
        val open = com.superflix.app.tv.ui.components.Parental.unlocked
        val favs = p.favorites
        // Adultos nunca fuera de su categoría. Un favorito no se oculta nunca por estar "sin señal".
        channels.filter {
            it.category != Cat.ADULT && it.id !in p.hiddenChannels &&
                !(p.hideDead && p.isDead(it.id) && it.id !in favs) && !p.isLocked(it.category, open)
        }
    }
    private val byCategoryState = androidx.compose.runtime.derivedStateOf { visibleState.value.groupBy { it.category } }

    fun visible(): List<Channel> = visibleState.value

    fun countIn(cat: String): Int = byCategoryState.value[cat]?.size ?: 0

    private class Config(val sources: List<Source>, val radio: List<Source>, val genres: List<String>)

    private fun readConfig(): Config {
        val txt = if (configFile.exists()) configFile.readText() else ctx.assets.open("sources.json").bufferedReader().readText()
        val o = try { JSONObject(txt) } catch (e: Exception) { JSONObject(ctx.assets.open("sources.json").bufferedReader().readText()) }
        fun parse(key: String): List<Source> {
            val a = o.optJSONArray(key) ?: return emptyList()
            // Una fuente mal escrita en el archivo remoto se ignora en vez de cerrar la app.
            return (0 until a.length()).mapNotNull { idx -> try {
                val s = a.getJSONObject(idx)
                val m = s.optJSONArray("mirrors")
                Source(s.getString("id"), s.optString("name"), s.optString("short", s.optString("name")), s.getString("url"),
                    s.optString("epg"), s.optInt("priority", 5), s.optBoolean("enabled", true), s.optBoolean("spain", true),
                    if (m == null) emptyList() else (0 until m.length()).map { i -> m.getString(i) }, s.optBoolean("adult", false),
                    s.optString("category").ifBlank { null })
            } catch (e: Exception) { null } }
        }
        // Id estable por dirección (no por posición), para que borrar una lista no descoloque las demás.
        val custom = App.prefs.customLists.mapIndexed { i, u -> Source("user" + Integer.toHexString(u.hashCode()), "Mi lista ${i + 1}", "Mi lista", u, "", 5, true, true) }
        val g = o.optJSONArray("radioGenres")
        return Config((parse("tv") + custom).sortedBy { it.priority }, parse("radio"),
            if (g == null) emptyList() else (0 until g.length()).mapNotNull { g.optString(it).ifBlank { null } })
    }

    private suspend fun applyConfig() {
        val c = withContext(Dispatchers.IO) { readConfig() }
        withContext(Dispatchers.Main) { sources = c.sources; radioSources = c.radio; radioGenres = c.genres }
    }

    private var pending = false
    private var pendingForce = false

    private suspend fun refreshConfig() {
        try {
            val t = Net.text(REMOTE_CONFIG)
            JSONObject(t) // valida
            withContext(Dispatchers.IO) { configFile.writeText(t) }
        } catch (_: Exception) { }
    }

    suspend fun load(force: Boolean = false) {
        // Si ya está cargando, se apunta y se repite al terminar (antes se perdía la petición).
        if (loading) { pending = true; pendingForce = pendingForce || force; return }
        loading = true
        try {
            applyConfig()
            // Arranque rápido: la lista ya preparada de la última vez; si no vale, se prepara desde las listas guardadas
            if (channels.isEmpty()) {
                if (withContext(Dispatchers.IO) { loadSnapshot() }) {
                    // Con la portada ya a la vista, las listas se revisan unos segundos después
                    if (!force) kotlinx.coroutines.delay(8_000)
                } else withContext(Dispatchers.Default) { build(fromCacheOnly = true) }
            }
            refreshConfig()
            applyConfig()
            withContext(Dispatchers.Default) { build(fromCacheOnly = false, force = force) }
        } catch (e: Exception) {
        } finally {
            loading = false
        }
        if (pending) { val f = pendingForce; pending = false; pendingForce = false; load(f) }
    }

    private suspend fun fetch(s: Source, cacheOnly: Boolean, force: Boolean): Pair<M3u.Playlist?, SourceStatus> {
        val f = File(dir, "${s.id}.m3u")
        val fresh = f.exists() && System.currentTimeMillis() - f.lastModified() < MAX_AGE
        var text: String? = null
        var msg = ""
        if (!cacheOnly && (force || !fresh)) {
            // Prueba la dirección principal y, si falla, las alternativas (copias de la misma lista).
            for (u in listOf(s.url) + s.mirrors) {
                try {
                    val t = Net.text(u)
                    if (t.contains("#EXTINF")) { text = t; msg = ""; withContext(Dispatchers.IO) { f.writeText(t) }; break } else msg = "Lista vacía"
                } catch (e: Exception) { msg = "Sin conexión con la lista (${e.message ?: "error"})" }
            }
        }
        if (text == null && f.exists()) text = withContext(Dispatchers.IO) { f.readText() }
        if (text == null) return null to SourceStatus(0, false, msg.ifBlank { "Pendiente de descarga" }, 0)
        val pl = M3u.parse(text)
        return pl to SourceStatus(pl.entries.size, msg.isBlank(), msg.ifBlank { "Actualizada" }, f.lastModified())
    }

    private suspend fun build(fromCacheOnly: Boolean, force: Boolean = false) = coroutineScope {
        val adultOn = App.prefs.adultEnabled && App.prefs.pinHash != null
        val active = sources.filter { it.enabled && it.id !in App.prefs.disabledSources && (!it.adult || adultOn) }
        val results = active.map { s -> async(Dispatchers.IO) { s to fetch(s, fromCacheOnly, force) } }.awaitAll()
        val merged = LinkedHashMap<String, Channel>()
        val epg = LinkedHashSet<String>()
        val st = HashMap<String, SourceStatus>()
        for ((src, res) in results) {
            val (pl, status) = res
            st[src.id] = status
            if (pl == null) continue
            if (src.epg.isNotBlank()) epg += src.epg
            epg += pl.epgUrls.take(2)
            for (e in pl.entries) {
                val group = e.attrs["group-title"].orEmpty()
                val adult = src.adult || Cat.isAdult(group, e.name)
                if (adult && !adultOn) continue
                if (isUnplayable(e.url)) continue
                val key = channelKey(e.name)
                val stream = StreamRef(e.url, src.id, e.userAgent ?: e.attrs["http-user-agent"], e.referer ?: e.attrs["http-referrer"])
                val existing = merged[key]
                if (existing != null) {
                    if (existing.streams.none { it.url == e.url }) {
                        merged[key] = existing.copy(
                            streams = existing.streams + stream,
                            logo = existing.logo ?: e.attrs["tvg-logo"]?.takeIf { it.isNotBlank() },
                            tvgId = existing.tvgId ?: e.attrs["tvg-id"]?.takeIf { it.isNotBlank() },
                        )
                    }
                } else {
                    merged[key] = Channel(
                        id = key,
                        name = cleanName(e.name),
                        logo = e.attrs["tvg-logo"]?.takeIf { it.isNotBlank() },
                        category = if (adult) Cat.ADULT else src.category ?: Cat.classify(group, e.name, src.spain),
                        group = group,
                        tvgId = e.attrs["tvg-id"]?.takeIf { it.isNotBlank() },
                        streams = listOf(stream),
                        sourceId = src.id,
                        country = e.attrs["tvg-country"].orEmpty(),
                    )
                }
            }
        }
        val list = merged.values.mapIndexed { i, c -> c.copy(number = i + 1) }
        withContext(Dispatchers.Main) {
            if (list.isNotEmpty() || channels.isEmpty()) channels = list
            status = st
            epgUrls = epg.toList()
        }
        // Se guarda en cuanto está preparada (no al cerrar: al apagar con el mando no daría tiempo)
        if (!fromCacheOnly && list.isNotEmpty()) withContext(Dispatchers.IO) { saveSnapshot(list, st, epg.toList(), signature()) }
    }

    // ---- Lista preparada (instantánea) ----
    private val snapFile = File(ctx.filesDir, "canales-preparados.json")

    /** Qué listas y opciones se usaron: si cambian, la instantánea ya no vale. */
    private fun signature(): String {
        val adultOn = App.prefs.adultEnabled && App.prefs.pinHash != null
        val ids = sources.filter { it.enabled && it.id !in App.prefs.disabledSources && (!it.adult || adultOn) }.map { it.id }.sorted()
        return "v1|$adultOn|" + ids.joinToString(",")
    }

    private fun saveSnapshot(list: List<Channel>, st: Map<String, SourceStatus>, epg: List<String>, sig: String) {
        try {
            val arr = org.json.JSONArray()
            for (c in list) {
                val o = JSONObject()
                o.put("i", c.id); o.put("n", c.name); o.put("c", c.category); o.put("g", c.group); o.put("s", c.sourceId); o.put("#", c.number)
                c.logo?.let { o.put("l", it) }; c.tvgId?.let { o.put("t", it) }
                if (c.country.isNotEmpty()) o.put("co", c.country)
                if (c.tags.isNotEmpty()) o.put("tg", c.tags)
                val sa = org.json.JSONArray()
                for (r in c.streams) {
                    val so = JSONObject(); so.put("u", r.url); so.put("s", r.sourceId)
                    r.userAgent?.let { so.put("a", it) }; r.referer?.let { so.put("r", it) }
                    sa.put(so)
                }
                o.put("x", sa)
                arr.put(o)
            }
            val stJ = JSONObject()
            st.forEach { (k, v) -> stJ.put(k, JSONObject().put("n", v.count).put("ok", v.ok).put("m", v.message).put("t", v.time)) }
            val root = JSONObject().put("sig", sig).put("ch", arr).put("st", stJ).put("epg", org.json.JSONArray(epg))
            // Primero a un temporal y luego se cambia el nombre: un apagón nunca deja el archivo a medias
            val tmp = File(snapFile.path + ".tmp")
            tmp.writeText(root.toString())
            if (!tmp.renameTo(snapFile)) { snapFile.delete(); tmp.renameTo(snapFile) }
        } catch (_: Exception) { }
    }

    /** true si ha cargado la lista preparada de la última vez. */
    private suspend fun loadSnapshot(): Boolean {
        try {
            if (!snapFile.exists()) return false
            val root = JSONObject(snapFile.readText())
            if (root.optString("sig") != withContext(Dispatchers.Main) { signature() }) return false
            val arr = root.getJSONArray("ch")
            val list = ArrayList<Channel>(arr.length())
            for (i in 0 until arr.length()) {
                val o = arr.getJSONObject(i)
                val sa = o.getJSONArray("x")
                val streams = (0 until sa.length()).map { j ->
                    val so = sa.getJSONObject(j)
                    StreamRef(so.getString("u"), so.getString("s"), so.optString("a").ifEmpty { null }, so.optString("r").ifEmpty { null })
                }
                list += Channel(
                    id = o.getString("i"), name = o.getString("n"), logo = o.optString("l").ifEmpty { null },
                    category = o.getString("c"), group = o.optString("g"), tvgId = o.optString("t").ifEmpty { null },
                    streams = streams, sourceId = o.getString("s"), number = o.optInt("#"),
                    tags = o.optString("tg"), country = o.optString("co"),
                )
            }
            if (list.isEmpty()) return false
            val st = HashMap<String, SourceStatus>()
            root.optJSONObject("st")?.let { j -> j.keys().forEach { k -> val v = j.getJSONObject(k); st[k] = SourceStatus(v.optInt("n"), v.optBoolean("ok"), v.optString("m"), v.optLong("t")) } }
            val epg = root.optJSONArray("epg")?.let { a -> (0 until a.length()).map { a.getString(it) } }.orEmpty()
            withContext(Dispatchers.Main) {
                if (channels.isEmpty()) { channels = list; status = st; epgUrls = epg }
            }
            return true
        } catch (_: Exception) {
            return false   // dañada o de otra versión: se prepara como siempre
        }
    }

    private fun isUnplayable(url: String): Boolean {
        val u = url.lowercase()
        return u.contains("youtube.com") || u.contains("youtu.be") || u.contains("twitch.tv") || u.endsWith(".html") || u.endsWith(".php")
    }

    private fun cleanName(n: String) = n.replace(Regex("\\s*\\[(geo-blocked|not 24/7)]\\s*", RegexOption.IGNORE_CASE), " ").trim()

    /** Categorías con canales que ahora mismo están bloqueadas por el PIN. */
    fun lockedPresent(): List<String> {
        val open = com.superflix.app.tv.ui.components.Parental.unlocked
        val cats = channels.map { it.category }.toSet()
        return Cat.ORDER.filter { it in cats && (App.prefs.isLocked(it, open) || it == Cat.ADULT) }
    }

    /** Canales de música que solo vienen de listas internacionales (no en castellano). */
    fun isWorldOnly(c: Channel): Boolean = c.streams.all { s ->
        sources.firstOrNull { it.id == s.sourceId }?.let { it.category == Cat.MUSIC && !it.spain } == true
    }

    fun sourceName(id: String): String = sources.firstOrNull { it.id == id }?.short ?: id

    fun inCategory(cat: String): List<Channel> {
        val v = visible()
        val p = App.prefs
        return when {
            cat == Cat.FAVS -> v.filter { it.id in p.favorites && it.category != Cat.MUSIC }
            cat == Cat.FAVS_MUSIC -> v.filter { it.id in p.favorites && it.category == Cat.MUSIC }
            cat == Cat.RECENT -> p.recents.mapNotNull { id -> v.firstOrNull { it.id == id } }
            cat == Cat.ALL -> v
            cat.startsWith("src:") -> v.filter { cat.removePrefix("src:") in it.sources }
            cat in byCategoryState.value -> byCategoryState.value[cat].orEmpty()
            cat == Cat.ADULT -> if (p.isLocked(Cat.ADULT, com.superflix.app.tv.ui.components.Parental.unlocked)) emptyList()
                else channels.filter { it.category == Cat.ADULT && it.id !in p.hiddenChannels }
            p.isLocked(cat, com.superflix.app.tv.ui.components.Parental.unlocked) -> emptyList()
            else -> v.filter { it.category == cat }
        }
    }
}
