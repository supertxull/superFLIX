package com.superflix.app.data

import java.util.Locale

object Fmt {
    private val videoExt = setOf("mkv", "mp4", "avi", "m4v", "mov", "webm", "ts", "m2ts", "mts", "wmv", "mpg", "mpeg", "flv", "3gp", "ogv", "vob")
    private val subExt = setOf("srt", "ass", "ssa", "vtt", "sub", "idx")
    private val junkExt = setOf("txt", "nfo", "url", "lnk", "exe", "bat", "jpg", "jpeg", "png", "gif", "bmp", "website", "html", "htm", "db", "sfv", "md5", "torrent", "dat")

    fun ext(p: String) = p.substringAfterLast('.', "").lowercase(Locale.ROOT)
    fun isVideo(p: String) = ext(p) in videoExt
    fun isSub(p: String) = ext(p) in subExt

    /** Qué se marca por defecto: vídeos y subtítulos (sin "sample"), o todo si no hay vídeos. */
    fun defaultSelected(path: String, size: Long, hasVideo: Boolean): Boolean {
        val lower = path.lowercase(Locale.ROOT)
        if (!hasVideo) return ext(path) !in junkExt || size > 50L * 1024 * 1024
        if (isVideo(path)) return !(lower.contains("sample") && size < 400L * 1024 * 1024)
        return isSub(path)
    }

    fun size(b: Long): String = when {
        b >= 1L shl 40 -> String.format(Locale("es"), "%.2f TB", b / (1L shl 40).toDouble())
        b >= 1L shl 30 -> String.format(Locale("es"), "%.2f GB", b / (1L shl 30).toDouble())
        b >= 1L shl 20 -> String.format(Locale("es"), "%.0f MB", b / (1L shl 20).toDouble())
        b >= 1024 -> String.format(Locale("es"), "%.0f KB", b / 1024.0)
        else -> "$b B"
    }

    fun speed(bps: Int): String = when {
        bps >= 1 shl 20 -> String.format(Locale("es"), "%.1f MB/s", bps / (1 shl 20).toDouble())
        bps >= 1024 -> String.format(Locale("es"), "%.0f KB/s", bps / 1024.0)
        else -> "0 KB/s"
    }

    fun eta(sec: Long): String = when {
        sec < 0 -> "—"
        sec < 60 -> "menos de 1 min"
        sec < 3600 -> "${sec / 60} min"
        sec < 86_400 -> "${sec / 3600} h ${(sec % 3600) / 60} min"
        else -> "más de 1 día"
    }

    fun pct(f: Float) = String.format(Locale("es"), "%.1f %%", f * 100)
}
