package com.superflix.app.data

import android.content.Context
import android.os.Environment
import android.util.Log
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.superflix.app.App
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.util.Locale

enum class Kind { MOVIE, SHOW }
enum class Source { DISK, DOWNLOADED }

/** Un vídeo concreto en el disco. */
data class VFile(
    val file: File,
    val size: Long,
    val modified: Long,
    val season: Int = 0,
    val episode: Int = 0,
    val epTitle: String = "",
) {
    val path: String get() = file.absolutePath
    val label: String get() = if (episode > 0) "T$season · E${"%02d".format(episode)}  ${epTitle}" else file.name
}

/** Una película o una serie de la biblioteca (una serie agrupa sus episodios). */
data class LibItem(
    val id: String,
    val kind: Kind,
    val title: String,
    val year: Int?,
    val files: List<VFile>,
    val source: Source,
    val folder: File,
    val localPoster: File?,
) {
    val size: Long get() = files.sumOf { it.size }
    val added: Long get() = files.maxOfOrNull { it.modified } ?: 0
    /** Etiquetas de calidad sacadas del nombre del archivo (2160p, HDR…). */
    val tags: List<String> get() {
        val n = files.firstOrNull()?.file?.name?.lowercase(Locale.ROOT) ?: return emptyList()
        val t = mutableListOf<String>()
        when {
            "2160p" in n || "4k" in n || "uhd" in n -> t += "4K"
            "1080p" in n -> t += "1080p"
            "720p" in n -> t += "720p"
        }
        if ("hdr" in n || "dv" in n.split('.', ' ', '-', '_')) t += "HDR"
        if ("remux" in n) t += "REMUX"
        return t
    }
}

/** Busca vídeos en los discos USB y en la carpeta de descargas, y los agrupa en películas y series. */
object Library {
    val items = mutableStateListOf<LibItem>()
    var scanning by mutableStateOf(false); private set
    var lastScan by mutableStateOf(0L); private set
    var needsPermission by mutableStateOf(false); private set

    private val skipDirs = setOf("android", "lost.dir", ".trash", "\$recycle.bin", "system volume information", ".thumbnails", "dcim", "music", "podcasts", "ringtones", "alarms", "notifications")
    private const val MIN_SIZE = 40L * 1024 * 1024

    fun scan(ctx: Context) {
        if (scanning) return
        scanning = true
        App.scope.launch {
            val found = withContext(Dispatchers.IO) {
                try { doScan(ctx) } catch (e: Throwable) { Log.w("superFLIX", "scan", e); emptyList() }
            }
            items.clear(); items.addAll(found)
            scanning = false; lastScan = System.currentTimeMillis()
            Tmdb.fetchMissing(found)
        }
    }

    private fun roots(ctx: Context): List<File> {
        val r = linkedSetOf<File>()
        Storage.volumes(ctx).filter { it.removable && !it.ownFolder }.forEach { r += it.root }
        // Carpeta de descargas (puede estar en la memoria interna o en la carpeta propia del USB)
        r += File(App.prefs.saveDir)
        r += File(Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_MOVIES).path)
        return r.filter { it.exists() }
            // Si una raíz está dentro de otra, basta con la de fuera
            .let { l -> l.filter { a -> l.none { b -> b != a && a.path.startsWith(b.path.trimEnd('/') + "/") } } }
    }

    private fun doScan(ctx: Context): List<LibItem> {
        needsPermission = !Storage.hasAllFiles()
        Diag.step("Biblioteca: empezando a buscar vídeos")
        val videos = mutableListOf<File>()
        val posters = HashMap<String, File>()          // carpeta -> poster.jpg/folder.jpg/cover.jpg
        val namedPosters = HashMap<String, File>()     // carpeta/nombre -> nombre-poster.jpg
        fun walk(d: File, depth: Int) {
            if (depth > 7 || videos.size > 20_000) return
            val list = try { d.listFiles() } catch (_: Exception) { null } ?: return
            for (f in list) {
                val n = f.name
                if (n.startsWith(".")) continue
                if (f.isDirectory) {
                    if (n.lowercase(Locale.ROOT) !in skipDirs) walk(f, depth + 1)
                    continue
                }
                val ext = Fmt.ext(n)
                if (Fmt.isVideo(n)) {
                    val len = f.length()
                    if (len >= MIN_SIZE && !(n.lowercase(Locale.ROOT).contains("sample") && len < 400L * 1024 * 1024)) videos += f
                } else if (ext in setOf("jpg", "jpeg", "png", "webp")) {
                    val base = n.substringBeforeLast('.').lowercase(Locale.ROOT)
                    when {
                        base in setOf("poster", "folder", "cover", "movie", "show") -> posters[d.path] = f
                        base.endsWith("-poster") || base.endsWith("-cover") -> namedPosters["${d.path}/${base.substringBeforeLast('-')}"] = f
                    }
                }
            }
        }
        roots(ctx).forEach { Diag.step("Biblioteca: recorriendo ${it.path}"); walk(it, 0) }
        Diag.step("Biblioteca: ${videos.size} vídeos encontrados")

        // ¿Qué rutas son descargas de superFLIX?
        val downloaded = HashSet<String>()
        App.engine.items.toList().filter { it.done }.forEach { d -> d.files.filter { it.selected }.forEach { downloaded += d.fileOf(it).absolutePath } }

        val movies = mutableListOf<LibItem>()
        val shows = LinkedHashMap<String, MutableList<Pair<VFile, File>>>()
        for (f in videos) {
            val base = f.name.substringBeforeLast('.')
            val dir = f.parentFile ?: continue
            val ep = Naming.episode(base, f.path)
            if (ep != null) {
                val vf = VFile(f, f.length(), f.lastModified(), ep.season, ep.episode, ep.title)
                shows.getOrPut(ep.show.lowercase(Locale.ROOT)) { mutableListOf() } += vf to dir
            } else {
                val (title, year) = Naming.movie(base, dir.name)
                val poster = namedPosters["${dir.path}/${base.lowercase(Locale.ROOT)}"] ?: posters[dir.path]
                movies += LibItem(
                    "m:" + f.path, Kind.MOVIE, title.ifBlank { base }, year,
                    listOf(VFile(f, f.length(), f.lastModified())),
                    if (f.absolutePath in downloaded) Source.DOWNLOADED else Source.DISK, dir, poster,
                )
            }
        }
        val showItems = shows.map { (key, eps) ->
            val sorted = eps.sortedWith(compareBy({ it.first.season }, { it.first.episode }))
            val first = sorted.first()
            val showDir = File(Naming.showDir(first.first.path))
            val title = Naming.episode(first.first.file.name.substringBeforeLast('.'), first.first.path)?.show ?: key
            val poster = posters[showDir.path] ?: sorted.firstNotNullOfOrNull { posters[it.second.path] }
            LibItem(
                "s:$key", Kind.SHOW, title, null, sorted.map { it.first },
                if (sorted.all { it.first.path in downloaded }) Source.DOWNLOADED else Source.DISK, showDir, poster,
            )
        }
        return (movies + showItems).sortedBy { it.title.lowercase(Locale.ROOT) }
    }

    fun find(id: String): LibItem? = items.firstOrNull { it.id == id }

    /**
     * Borra los vídeos elegidos (y sus subtítulos y carátula si ya no queda nada),
     * y las carpetas que se queden vacías. Devuelve los bytes liberados y los fallos.
     */
    suspend fun delete(item: LibItem, which: List<VFile>, removeEmpty: Boolean): Pair<Long, Int> = withContext(Dispatchers.IO) {
        var freed = 0L; var failed = 0
        val dirs = linkedSetOf<File>()
        for (v in which) {
            val f = v.file
            val base = f.name.substringBeforeLast('.')
            val dir = f.parentFile
            val len = f.length()
            if (f.delete() || !f.exists()) freed += len else { failed++; continue }
            App.prefs.setPosition(f.absolutePath, 0)
            // Subtítulos con el mismo nombre
            dir?.listFiles()?.filter { it.isFile && Fmt.isSub(it.name) && it.name.startsWith(base) }?.forEach { freed += it.length(); it.delete() }
            if (dir != null) dirs += dir
        }
        if (removeEmpty) {
            val keep = (Storage.volumes(App.inst).map { it.root.path } + App.prefs.saveDir).toSet()
            // Solo se borra una carpeta si lo que queda en ella son "restos" (subtítulos, carátulas, .nfo…)
            val leftovers = setOf("srt", "ass", "ssa", "vtt", "sub", "idx", "jpg", "jpeg", "png", "webp", "nfo", "txt", "url", "sfv", "md5")
            fun onlyLeftovers(d: File): Boolean = d.walkTopDown().filter { it.isFile }.all { Fmt.ext(it.name) in leftovers }
            for (d0 in dirs) {
                var d: File? = d0
                repeat(2) { // la carpeta del vídeo y, en series, la de la serie
                    val cur = d ?: return@repeat
                    if (cur.path in keep || cur.path.count { it == '/' } < 3 || !cur.exists() || !onlyLeftovers(cur)) return@repeat
                    cur.deleteRecursively()
                    d = cur.parentFile
                }
            }
        }
        // Si era una descarga de superFLIX y ya no queda ningún vídeo suyo, quitarla de la lista de Torrents
        withContext(Dispatchers.Main) {
            App.engine.items.toList().filter { it.done }.forEach { d ->
                val vids = d.files.filter { it.selected && it.isVideo }
                if (vids.isNotEmpty() && vids.none { d.fileOf(it).exists() }) App.engine.remove(d.hash, false)
            }
        }
        Pair(freed, failed)
    }

    /** "Seguir viendo": vídeos empezados, del último que viste al primero. */
    fun continueWatching(): List<Pair<LibItem, VFile>> {
        val out = mutableListOf<Triple<LibItem, VFile, Long>>()
        for (it in items) for (v in it.files) {
            val t = App.prefs.watchedAt(v.path)
            if (t > 0 && App.prefs.position(v.path) > 0) out += Triple(it, v, t)
        }
        return out.sortedByDescending { it.third }.take(12).map { it.first to it.second }
    }
}

/** Saca el título, el año o la temporada y el episodio a partir del nombre del archivo. */
object Naming {
    data class Ep(val show: String, val season: Int, val episode: Int, val title: String)

    private val se = Regex("""(?i)^(.*?)[\s._\-\[(]*s(\d{1,2})[\s._\-]*e(\d{1,3})(.*)$""")
    private val x = Regex("""(?i)^(.*?)[\s._\-\[(]*(\d{1,2})x(\d{2,3})(?!\d)(.*)$""")
    private val seasonDir = Regex("""(?i)^(temporada|season|temp\.?|t|s)\s*0*(\d{1,2})$""")
    private val junk = Regex("""(?i)\b(1080p|720p|2160p|480p|4k|uhd|bluray|blu-ray|brrip|bdrip|webrip|web-dl|webdl|web|hdtv|x264|x265|h264|h265|hevc|dvdrip|xvid|castellano|spanish|español|esp|dual|vose|ac3|dts|aac|hdr|microhd|proper|repack|extended|remux)\b.*""")

    fun pretty(s: String): String =
        s.replace('.', ' ').replace('_', ' ').replace(junk, "").replace(Regex("""[\[(][^\])]*[\])]"""), " ")
            .replace(Regex("""[\s\-]+$"""), "").replace(Regex("\\s+"), " ").trim()

    fun showDir(path: String): String {
        val dir = path.substringBeforeLast('/', "")
        val last = dir.substringAfterLast('/')
        return if (seasonDir.matches(last.trim())) dir.substringBeforeLast('/', "") else dir
    }

    fun episode(base: String, path: String): Ep? {
        val m = se.find(base) ?: x.find(base) ?: return null
        val season = m.groupValues[2].toInt(); val ep = m.groupValues[3].toInt()
        val dirs = path.split('/').filter { it.isNotBlank() }
        val parent = dirs.getOrNull(dirs.size - 2).orEmpty()
        val folderShow = if (seasonDir.matches(parent.trim())) dirs.getOrNull(dirs.size - 3).orEmpty() else parent
        var show = pretty(m.groupValues[1])
        if (show.isBlank()) show = pretty(folderShow)
        if (show.isBlank()) show = "Serie"
        val rest = pretty(m.groupValues[4]).trim(' ', '-', '.')
        val title = if (rest.length > 2) rest else "Episodio $ep"
        return Ep(show.split(' ').joinToString(" ") { w -> w.replaceFirstChar { it.uppercase() } }, season, ep, title)
    }

    fun movie(base: String, folder: String): Pair<String, Int?> {
        val src = if (Regex("""(?i)^(vts|video_ts|movie|pelicula|bdmv)""").containsMatchIn(base)) folder else base
        var s = src.replace('.', ' ').replace('_', ' ')
        var year: Int? = null
        val y = Regex("""(19[3-9]\d|20[0-4]\d)""").findAll(s).lastOrNull()
        if (y != null && y.range.first > 1) { year = y.value.toInt(); s = s.substring(0, y.range.first) }
        s = pretty(s)
        if (s.isBlank()) s = pretty(src)
        return s to year
    }
}
