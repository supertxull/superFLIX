package com.superflix.app.tv.data

import android.content.Context
import android.util.Xml
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.xmlpull.v1.XmlPullParser
import java.io.File
import java.text.SimpleDateFormat
import java.util.Locale

/** Guía de programación (XMLTV). Solo guarda lo que se emite ahora y las próximas 24 h para no gastar memoria. */
class EpgRepository(private val ctx: Context) {
    var guide by mutableStateOf<Map<String, List<Programme>>>(emptyMap()); private set
    private val dir = File(ctx.cacheDir, "epg").apply { mkdirs() }
    private var loading = false

    suspend fun load(urls: List<String>, channels: List<Channel>) {
        if (loading || urls.isEmpty()) return
        loading = true
        try {
            val wanted = HashSet<String>()
            val byName = HashMap<String, String>()
            channels.forEach { c ->
                c.tvgId?.let { wanted += it.lowercase() }
                byName[channelKey(c.name)] = c.id
            }
            val result = HashMap<String, MutableList<Programme>>()
            for ((i, url) in urls.take(4).withIndex()) {
                val f = File(dir, "g$i.xml")
                try {
                    if (!f.exists() || System.currentTimeMillis() - f.lastModified() > 8 * 3600_000L) Net.download(url, f)
                    withContext(Dispatchers.IO) { parse(f, wanted, result) }
                } catch (_: Exception) { }
            }
            result.values.forEach { it.sortBy { p -> p.start } }
            withContext(Dispatchers.Main) { guide = result }
        } finally { loading = false }
    }

    private fun parse(f: File, wanted: Set<String>, out: HashMap<String, MutableList<Programme>>) {
        val now = System.currentTimeMillis()
        val horizon = now + 24 * 3600_000L
        val fmt = SimpleDateFormat("yyyyMMddHHmmss Z", Locale.US)
        val fmtNoZone = SimpleDateFormat("yyyyMMddHHmmss", Locale.US)
        fun time(s: String?): Long = try {
            if (s == null) 0 else if (s.trim().length > 14) fmt.parse(s.trim())!!.time else fmtNoZone.parse(s.trim().take(14))!!.time
        } catch (e: Exception) { 0 }

        Net.openMaybeGzip(f).use { input ->
            val p = Xml.newPullParser()
            p.setFeature(XmlPullParser.FEATURE_PROCESS_NAMESPACES, false)
            p.setInput(input, null)
            var ev = p.eventType
            var ch: String? = null; var start = 0L; var stop = 0L; var title: String? = null; var desc: String? = null
            var keep = false
            while (ev != XmlPullParser.END_DOCUMENT) {
                when (ev) {
                    XmlPullParser.START_TAG -> when (p.name) {
                        "programme" -> {
                            ch = p.getAttributeValue(null, "channel")?.lowercase()
                            keep = ch != null && ch in wanted
                            if (keep) {
                                start = time(p.getAttributeValue(null, "start")); stop = time(p.getAttributeValue(null, "stop"))
                                keep = stop > now && start < horizon
                            }
                            title = null; desc = null
                        }
                        "title" -> if (keep && title == null) title = p.nextText()
                        "desc" -> if (keep && desc == null) desc = p.nextText()
                    }
                    XmlPullParser.END_TAG -> if (p.name == "programme" && keep && ch != null && title != null) {
                        out.getOrPut(ch) { mutableListOf() }.add(Programme(start, stop, title!!.trim(), desc?.trim()))
                        keep = false
                    }
                }
                ev = p.next()
            }
        }
    }

    fun nowNext(c: Channel?, now: Long = System.currentTimeMillis()): Pair<Programme?, Programme?> {
        val list = c?.tvgId?.lowercase()?.let { guide[it] } ?: return null to null
        val idx = list.indexOfFirst { it.start <= now && it.stop > now }
        if (idx < 0) return null to list.firstOrNull { it.start > now }
        return list[idx] to list.getOrNull(idx + 1)
    }
}
