package com.superflix.app.data

import android.util.Log
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.superflix.app.App
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.io.File
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import java.util.Locale

/** Datos de TMDB de una película o serie. */
data class Meta(
    val found: Boolean,
    val title: String = "",
    val year: String = "",
    val overview: String = "",
    val rating: Double = 0.0,
    val poster: String = "",   // ruta local de la carátula descargada
    val backdrop: String = "", // ruta local del fondo
    val checkedAt: Long = 0,
)

/**
 * Carátulas y sinopsis de TMDB (themoviedb.org). Gratis para uso no comercial citando a TMDB.
 * Cada carátula se descarga una sola vez y se guarda en la TV Box.
 */
object Tmdb {
    private const val API = "https://api.themoviedb.org/3"
    private const val IMG = "https://image.tmdb.org/t/p/"
    val meta = mutableStateMapOf<String, Meta>()
    var status by mutableStateOf(""); private set
    private var loaded = false
    @Volatile private var running = false

    private val cacheFile get() = File(App.inst.filesDir, "tmdb.json")
    private val imgDir get() = File(App.inst.filesDir, "caratulas").apply { mkdirs() }

    fun key(item: LibItem) = "${item.kind}|${item.title.lowercase(Locale.ROOT)}|${item.year ?: ""}"
    fun of(item: LibItem): Meta? = meta[key(item)]?.takeIf { it.found }

    private fun load() {
        if (loaded) return
        loaded = true
        try {
            val o = JSONObject(cacheFile.readText())
            o.keys().forEach { k ->
                val m = o.getJSONObject(k)
                meta[k] = Meta(m.optBoolean("f"), m.optString("t"), m.optString("y"), m.optString("o"), m.optDouble("r", 0.0), m.optString("p"), m.optString("b"), m.optLong("c"))
            }
        } catch (_: Exception) { }
    }

    private fun save() {
        try {
            val o = JSONObject()
            meta.toMap().forEach { (k, m) ->
                o.put(k, JSONObject().put("f", m.found).put("t", m.title).put("y", m.year).put("o", m.overview).put("r", m.rating).put("p", m.poster).put("b", m.backdrop).put("c", m.checkedAt))
            }
            val t = File(cacheFile.path + ".tmp"); t.writeText(o.toString()); t.renameTo(cacheFile)
        } catch (_: Exception) { }
    }

    private fun get(url: String): Pair<Int, String> {
        val c = URL(url).openConnection() as HttpURLConnection
        c.connectTimeout = 10_000; c.readTimeout = 15_000
        c.setRequestProperty("Accept", "application/json")
        return try {
            val code = c.responseCode
            code to (if (code in 200..299) c.inputStream else c.errorStream)?.bufferedReader()?.use { it.readText() }.orEmpty()
        } finally { c.disconnect() }
    }

    private fun download(url: String, dest: File): Boolean = try {
        val c = URL(url).openConnection() as HttpURLConnection
        c.connectTimeout = 10_000; c.readTimeout = 20_000
        if (c.responseCode in 200..299) {
            val tmp = File(dest.path + ".tmp")
            c.inputStream.use { i -> tmp.outputStream().use { i.copyTo(it) } }
            tmp.renameTo(dest)
        } else false
    } catch (_: Exception) { false }

    /** Comprueba una clave. Devuelve null si vale, o el motivo si no. */
    suspend fun check(k: String): String? = withContext(Dispatchers.IO) {
        if (k.isBlank()) return@withContext "Escribe la clave"
        try {
            val (code, _) = get("$API/configuration?api_key=${enc(k.trim())}")
            when (code) {
                in 200..299 -> null
                401 -> "TMDB dice que la clave no es válida (¿está aprobada? ¿es la de 32 caracteres?)"
                else -> "TMDB respondió con el código $code"
            }
        } catch (e: Exception) { "No se pudo conectar con TMDB: ${e.message}" }
    }

    /** Busca en TMDB lo que aún no tenga datos (en segundo plano, sin prisas). */
    fun fetchMissing(items: List<LibItem>) {
        load()
        val k = App.prefs.tmdbKey
        if (k.isBlank() || running) return
        val week = 7L * 24 * 3600_000
        val todo = items.filter { val m = meta[key(it)]; m == null || (!m.found && System.currentTimeMillis() - m.checkedAt > week) }
        if (todo.isEmpty()) return
        running = true
        App.scope.launch {
            var n = 0
            for (it in todo) {
                if (App.prefs.tmdbKey != k) break
                status = "Buscando carátulas… ${++n} de ${todo.size}"
                val m = withContext(Dispatchers.IO) { lookup(k, it) } ?: break  // null = error de red o de clave
                meta[key(it)] = m
                if (n % 10 == 0) withContext(Dispatchers.IO) { save() }
                delay(150)
            }
            withContext(Dispatchers.IO) { save() }
            status = ""
            running = false
        }
    }

    /** Vuelve a buscar todo (al cambiar la clave). */
    fun refreshAll() {
        meta.keys.toList().forEach { k -> if (meta[k]?.found == false) meta.remove(k) }
        fetchMissing(Library.items.toList())
    }

    private fun lookup(k: String, item: LibItem): Meta? {
        return try {
            val tv = item.kind == Kind.SHOW
            val base = "$API/search/${if (tv) "tv" else "movie"}?api_key=${enc(k)}&language=es-ES&include_adult=false&query=${enc(item.title)}"
            var (code, body) = get(base + (item.year?.let { if (tv) "&first_air_date_year=$it" else "&year=$it" } ?: ""))
            if (code == 401) { status = "La clave de TMDB no es válida"; return null }
            if (code !in 200..299) return null
            var res = JSONObject(body).optJSONArray("results")
            if ((res == null || res.length() == 0) && item.year != null) {
                val r2 = get(base); code = r2.first; body = r2.second
                res = if (code in 200..299) JSONObject(body).optJSONArray("results") else null
            }
            val o = res?.optJSONObject(0) ?: return Meta(false, checkedAt = System.currentTimeMillis())
            val id = o.optLong("id")
            val pp = o.optString("poster_path").takeIf { it.startsWith("/") }
            val bp = o.optString("backdrop_path").takeIf { it.startsWith("/") }
            val pf = File(imgDir, "${if (tv) "tv" else "m"}$id.jpg")
            val bf = File(imgDir, "${if (tv) "tv" else "m"}${id}_fondo.jpg")
            if (pp != null && !pf.exists()) download("${IMG}w342$pp", pf)
            if (bp != null && !bf.exists()) download("${IMG}w1280$bp", bf)
            Meta(
                true,
                title = o.optString(if (tv) "name" else "title"),
                year = o.optString(if (tv) "first_air_date" else "release_date").take(4),
                overview = o.optString("overview"),
                rating = o.optDouble("vote_average", 0.0),
                poster = if (pf.exists()) pf.path else "",
                backdrop = if (bf.exists()) bf.path else "",
                checkedAt = System.currentTimeMillis(),
            )
        } catch (e: Exception) { Log.w("superFLIX", "tmdb", e); null }
    }

    private fun enc(s: String) = URLEncoder.encode(s, "UTF-8")
}
