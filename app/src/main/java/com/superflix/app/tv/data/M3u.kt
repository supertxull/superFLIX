package com.superflix.app.tv.data

/** Lector de listas M3U/M3U8 tolerante (atributos, #EXTVLCOPT y cabeceras estilo Kodi con '|'). */
object M3u {
    data class Entry(
        val name: String,
        val url: String,
        val attrs: Map<String, String>,
        val userAgent: String?,
        val referer: String?,
    )

    data class Playlist(val entries: List<Entry>, val epgUrls: List<String>)

    private val attrRe = Regex("""([A-Za-z0-9_-]+)="([^"]*)"""")

    fun parse(text: String): Playlist {
        val out = ArrayList<Entry>()
        val epg = ArrayList<String>()
        var name: String? = null
        var attrs: Map<String, String> = emptyMap()
        var ua: String? = null
        var ref: String? = null
        for (raw in text.lineSequence()) {
            val line = raw.trim().removePrefix("﻿")
            when {
                line.isEmpty() -> Unit
                line.startsWith("#EXTM3U") -> attrRe.findAll(line).forEach { m ->
                    val k = m.groupValues[1].lowercase()
                    if (k == "x-tvg-url" || k == "url-tvg" || k == "tvg-url") {
                        m.groupValues[2].split(',').map { it.trim() }.filter { it.startsWith("http") }.forEach { epg += it }
                    }
                }
                line.startsWith("#EXTINF") -> {
                    val comma = nameComma(line)
                    val head = if (comma >= 0) line.substring(0, comma) else line
                    attrs = attrRe.findAll(head).associate { it.groupValues[1].lowercase() to it.groupValues[2] }
                    name = (if (comma >= 0) line.substring(comma + 1).trim() else "").ifBlank { attrs["tvg-name"] ?: "Canal" }
                }
                line.startsWith("#EXTVLCOPT") -> {
                    val v = line.substringAfter(':')
                    when {
                        v.startsWith("http-user-agent=", true) -> ua = v.substringAfter('=')
                        v.startsWith("http-referrer=", true) || v.startsWith("http-referer=", true) -> ref = v.substringAfter('=')
                    }
                }
                line.startsWith("#EXTGRP:") -> if (attrs["group-title"].isNullOrBlank()) attrs = attrs + ("group-title" to line.substringAfter(':'))
                line.startsWith("#") -> Unit
                else -> {
                    val n = name
                    if (n != null) {
                        var url = line
                        var u = ua
                        var r = ref
                        if (url.contains('|')) {
                            val extra = url.substringAfter('|')
                            url = url.substringBefore('|')
                            extra.split('&').forEach { kv ->
                                val k = kv.substringBefore('=').lowercase()
                                val raw = kv.substringAfter('=', "")
                                val v = try { java.net.URLDecoder.decode(raw, "UTF-8") } catch (e: Exception) { raw }
                                if (k == "user-agent") u = v
                                if (k == "referer" || k == "referrer") r = v
                            }
                        }
                        if (url.startsWith("http", true)) out += Entry(n, url, attrs, u, r)
                    }
                    name = null; attrs = emptyMap(); ua = null; ref = null
                }
            }
        }
        return Playlist(out, epg)
    }

    private fun nameComma(line: String): Int {
        var inQ = false
        for (i in line.indices) {
            val c = line[i]
            if (c == '"') inQ = !inQ else if (c == ',' && !inQ) return i
        }
        return -1
    }
}
