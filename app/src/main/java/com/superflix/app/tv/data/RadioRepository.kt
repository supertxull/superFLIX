package com.superflix.app.tv.data

import android.content.Context
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.superflix.app.tv.App
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import java.io.File
import java.net.URLEncoder

/** Emisoras de radio: lista de TDTChannels (España) + directorio mundial Radio Browser. */
class RadioRepository(private val ctx: Context) {
    var stations by mutableStateOf<List<Channel>>(emptyList()); private set
    var loading by mutableStateOf(false); private set
    private val cache = HashMap<String, List<Channel>>()
    private val known = HashMap<String, Channel>()
    private val mirrors = listOf("de1", "nl1", "at1", "de2", "fi1")

    val groups: List<String> get() = stations.map { it.category }.distinct()

    suspend fun load(force: Boolean = false) {
        if (loading) return
        loading = true
        try {
            val all = ArrayList<Channel>()
            for (s in App.channels.radioSources.filter { it.enabled }) {
                val f = File(ctx.filesDir, "lists/${s.id}.m3u")
                var text: String? = null
                if (force || !f.exists() || System.currentTimeMillis() - f.lastModified() > 12 * 3600_000L) {
                    try { text = Net.text(s.url); withContext(Dispatchers.IO) { f.parentFile?.mkdirs(); f.writeText(text!!) } } catch (_: Exception) { }
                }
                if (text == null && f.exists()) text = withContext(Dispatchers.IO) { f.readText() }
                if (text == null) continue
                M3u.parse(text).entries.forEach { e ->
                    val g = e.attrs["group-title"].orEmpty().ifBlank { "Radios" }
                    all += Channel(
                        id = "r:" + channelKey(e.name), name = e.name, logo = e.attrs["tvg-logo"]?.takeIf { it.isNotBlank() },
                        category = prettyGroup(g), group = g, tvgId = e.attrs["tvg-id"], streams = listOf(StreamRef(e.url, s.id, e.userAgent, e.referer)),
                        sourceId = s.id, isRadio = true,
                    )
                }
            }
            val unique = all.distinctBy { it.id }
            unique.forEach { known[it.id] = it }
            withContext(Dispatchers.Main) { if (unique.isNotEmpty()) stations = unique }
        } finally { loading = false }
    }

    private fun prettyGroup(g: String): String {
        val n = Cat.norm(g)
        return when {
            n.contains("music") || n.contains("musica") -> "Musicales"
            n.contains("deport") -> "Deportivas"
            n.contains("informativ") || n.contains("generalista") || n.contains("noticia") -> "Generalistas e informativas"
            n.contains("auton") || n.contains("local") || n.contains("regional") -> "Autonómicas y locales"
            n.contains("internacional") -> "Internacionales"
            else -> g.replaceFirstChar { it.uppercase() }
        }
    }

    fun find(id: String): Channel? = known[id] ?: stations.firstOrNull { it.id == id }

    /** Busca en Radio Browser por género (tag), por nombre o por idioma. */
    suspend fun browse(tag: String? = null, name: String? = null, spanishWorld: Boolean = false): List<Channel> {
        val key = "$tag|$name|$spanishWorld"
        cache[key]?.let { return it }
        val q = buildString {
            append("hidebroken=true&order=clickcount&reverse=true&limit=80")
            if (tag != null) append("&tag=").append(URLEncoder.encode(tag, "UTF-8"))
            if (name != null) append("&name=").append(URLEncoder.encode(name, "UTF-8"))
            if (spanishWorld || name != null) append("&language=spanish") else append("&countrycode=ES")
        }
        for (m in mirrors) {
            try {
                val txt = Net.text("https://$m.api.radio-browser.info/json/stations/search?$q")
                val a = JSONArray(txt)
                val list = (0 until a.length()).mapNotNull {
                    val o = a.getJSONObject(it)
                    val url = o.optString("url_resolved").ifBlank { o.optString("url") }
                    if (!url.startsWith("http")) return@mapNotNull null
                    Channel(
                        id = "rb:" + o.optString("stationuuid"), name = o.optString("name").trim(), logo = o.optString("favicon").takeIf { f -> f.startsWith("http") },
                        category = tag ?: "Búsqueda", group = o.optString("tags"), tvgId = null, streams = listOf(StreamRef(url, "radiobrowser")),
                        sourceId = "radiobrowser", isRadio = true, tags = o.optString("tags"), country = o.optString("country"),
                    )
                }.distinctBy { it.name.lowercase() }
                list.forEach { known[it.id] = it }
                cache[key] = list
                return list
            } catch (_: Exception) { }
        }
        return emptyList()
    }

    val musicStations: List<Channel> get() = stations.filter { it.category == "Musicales" }
}
