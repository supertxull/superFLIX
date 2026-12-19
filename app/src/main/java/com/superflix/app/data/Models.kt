package com.superflix.app.data

import org.json.JSONArray
import org.json.JSONObject

/** Un archivo dentro del torrent. [index] es su posición real en el torrent (sin contar huecos). */
data class TFile(val index: Int, val path: String, val size: Long, val selected: Boolean) {
    val name: String get() = path.substringAfterLast('/')
    val isVideo: Boolean get() = Fmt.isVideo(path)
}

/** Una descarga guardada (sobrevive a reinicios). */
data class Download(
    val hash: String,
    val name: String,
    val saveDir: String,
    val files: List<TFile>,
    val autoPlay: Boolean,
    val done: Boolean,
    val paused: Boolean,
    val addedAt: Long,
    val doneAt: Long = 0,
    /** Si no está vacía: se descarga en la memoria interna y al terminar se pasa aquí. */
    val finalDir: String = "",
    /** Se está pasando al disco. */
    val moving: Boolean = false,
) {
    val wanted: Long get() = files.filter { it.selected }.sumOf { it.size }
    /** Vídeos elegidos, del más grande al más pequeño (el primero es la película). */
    val videos: List<TFile> get() = files.filter { it.selected && it.isVideo }.sortedByDescending { it.size }
    fun fileOf(f: TFile) = java.io.File(saveDir, f.path)

    fun toJson(): JSONObject = JSONObject().apply {
        put("hash", hash); put("name", name); put("saveDir", saveDir); put("autoPlay", autoPlay)
        put("done", done); put("paused", paused); put("addedAt", addedAt); put("doneAt", doneAt); put("finalDir", finalDir); put("moving", moving)
        put("files", JSONArray().apply {
            files.forEach { put(JSONObject().put("i", it.index).put("p", it.path).put("s", it.size).put("sel", it.selected)) }
        })
    }

    companion object {
        fun fromJson(o: JSONObject): Download {
            val arr = o.optJSONArray("files") ?: JSONArray()
            val files = (0 until arr.length()).map { arr.getJSONObject(it) }
                .map { TFile(it.getInt("i"), it.getString("p"), it.getLong("s"), it.getBoolean("sel")) }
            return Download(
                o.getString("hash"), o.getString("name"), o.getString("saveDir"), files,
                o.optBoolean("autoPlay"), o.optBoolean("done"), o.optBoolean("paused"),
                o.optLong("addedAt"), o.optLong("doneAt"), o.optString("finalDir"), o.optBoolean("moving"),
            )
        }
    }
}

/** Estado en vivo de una descarga (se refresca cada segundo). */
data class Live(
    val progress: Float = 0f,
    val doneBytes: Long = 0,
    val wantedBytes: Long = 0,
    val down: Int = 0,
    val up: Int = 0,
    val peers: Int = 0,
    val seeds: Int = 0,
    val state: String = "Preparando…",
    val error: String? = null,
    val etaSec: Long = -1,
)

enum class PState { RESOLVING, READY, ERROR }

/** Un enlace o .torrent recién añadido, esperando a que elijas qué archivos descargar. */
data class Pending(
    val id: Int,
    val label: String,
    val state: PState,
    val source: String = "",
    val name: String = "",
    val files: List<TFile> = emptyList(),
    val bytes: ByteArray? = null,
    val hash: String = "",
    val error: String? = null,
)
