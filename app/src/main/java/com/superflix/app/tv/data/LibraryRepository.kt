package com.superflix.app.tv.data

import android.Manifest
import android.content.ContentUris
import android.content.Context
import android.content.pm.PackageManager
import android.media.MediaScannerConnection
import android.net.Uri
import android.os.Build
import android.os.StatFs
import android.os.storage.StorageManager
import android.provider.MediaStore
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.core.content.ContextCompat
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File

enum class Kind { MOVIE, EPISODE, VIDEO, AUDIO, PHOTO }

data class MediaFile(
    val uri: Uri,
    val fileName: String,
    val title: String,
    val folder: String,
    val path: String,
    val duration: Long,
    val size: Long,
    val added: Long,
    val kind: Kind,
    val year: Int? = null,
    val show: String? = null,
    val season: Int = 0,
    val episode: Int = 0,
    val artist: String? = null,
    val album: String? = null,
    val albumId: Long = 0,
    val track: Int = 0,
    val poster: Uri? = null,
) {
    val key: String get() = uri.toString()
    val art: Uri? get() = when {
        kind == Kind.AUDIO && albumId > 0 -> ContentUris.withAppendedId(Uri.parse("content://media/external/audio/albumart"), albumId)
        kind == Kind.AUDIO -> poster
        else -> null
    }
}

data class Show(val name: String, val poster: Uri?, val episodes: List<MediaFile>) {
    val seasons: List<Int> get() = episodes.map { it.season }.distinct().sorted()
}

data class Album(val name: String, val artist: String, val art: Uri?, val tracks: List<MediaFile>)

data class Drive(val name: String, val removable: Boolean, val free: Long, val total: Long, val path: String?)

/** Biblioteca del disco duro / USB a partir del índice multimedia de Android (como hacen Kodi y Plex en local). */
class LibraryRepository(private val ctx: Context) {
    var movies by mutableStateOf<List<MediaFile>>(emptyList()); private set
    var shows by mutableStateOf<List<Show>>(emptyList()); private set
    var videos by mutableStateOf<List<MediaFile>>(emptyList()); private set
    var albums by mutableStateOf<List<Album>>(emptyList()); private set
    var songs by mutableStateOf<List<MediaFile>>(emptyList()); private set
    var photos by mutableStateOf<Map<String, List<MediaFile>>>(emptyMap()); private set
    var drives by mutableStateOf<List<Drive>>(emptyList()); private set
    var scanning by mutableStateOf(false); private set
    var lastScan = 0L; private set

    val recent: List<MediaFile> get() = (movies + shows.flatMap { it.episodes }).sortedByDescending { it.added }.take(20)

    fun hasAllFiles(): Boolean = Build.VERSION.SDK_INT >= 30 && android.os.Environment.isExternalStorageManager()

    fun hasPermission(): Boolean {
        if (hasAllFiles()) return true
        val perms = permissions()
        return perms.any { ContextCompat.checkSelfPermission(ctx, it) == PackageManager.PERMISSION_GRANTED }
    }

    fun permissions(): Array<String> = if (Build.VERSION.SDK_INT >= 33)
        arrayOf(Manifest.permission.READ_MEDIA_VIDEO, Manifest.permission.READ_MEDIA_AUDIO, Manifest.permission.READ_MEDIA_IMAGES)
    else arrayOf(Manifest.permission.READ_EXTERNAL_STORAGE)

    fun rescanDisks(done: () -> Unit) {
        Thread {
            val files = ArrayList<File>()
            drives.mapNotNull { it.path }.map { File(it) }.filter { it.canRead() }.forEach { walk(it, 0, files) }
            val media = files.filter { kindOf(it.name) != null }.map { it.path }.take(5000)
            if (media.isNotEmpty()) MediaScannerConnection.scanFile(ctx, media.toTypedArray(), null) { _, _ -> }
        }.start()
        done()
    }

    suspend fun scan() {
        if (scanning || !hasPermission()) return
        scanning = true
        try {
            val result = withContext(Dispatchers.IO) { doScan() }
            withContext(Dispatchers.Main) {
                movies = result.movies; shows = result.shows; videos = result.videos
                albums = result.albums; songs = result.songs; photos = result.photos; drives = result.drives
                lastScan = System.currentTimeMillis()
            }
        } finally { scanning = false }
    }

    private class Result(
        val movies: List<MediaFile>, val shows: List<Show>, val videos: List<MediaFile>, val albums: List<Album>,
        val songs: List<MediaFile>, val photos: Map<String, List<MediaFile>>, val drives: List<Drive>,
    )

    private val videoExt = setOf("mkv", "mp4", "m4v", "avi", "mov", "ts", "m2ts", "mts", "webm", "flv", "mpg", "mpeg", "3gp", "divx", "ogv")
    private val audioExt = setOf("mp3", "flac", "m4a", "aac", "ogg", "opus", "wav", "alac", "wma")
    private val imageExt = setOf("jpg", "jpeg", "png", "webp", "gif", "bmp", "heic")

    private fun kindOf(name: String): Kind? = when (name.substringAfterLast('.', "").lowercase()) {
        in videoExt -> Kind.VIDEO
        in audioExt -> Kind.AUDIO
        in imageExt -> Kind.PHOTO
        else -> null
    }

    /** Recorre las carpetas del disco (por si Android no ha indexado el USB). */
    private fun walk(dir: File, depth: Int, out: MutableList<File>) {
        if (depth > 10 || out.size > 60_000) return
        val list = try { dir.listFiles() } catch (e: Exception) { null } ?: return
        for (f in list) {
            val n = f.name
            if (n.startsWith(".") || n.startsWith("$") || n.equals("Android", true) || n.equals("LOST.DIR", true) || n.equals("System Volume Information", true)) continue
            if (f.isDirectory) walk(f, depth + 1, out) else if (kindOf(n) != null) out += f
        }
    }

    private fun safeQuery(cr: android.content.ContentResolver, uri: Uri, proj: Array<String>, sel: String?, args: Array<String>?, order: String?): android.database.Cursor? =
        try { cr.query(uri, proj, sel, args, order) } catch (e: Exception) { null }

    private fun doScan(): Result {
        val cr = ctx.contentResolver
        val drives = readDrives()
        val walked = ArrayList<File>()
        // Música y fotos: solo la carpeta elegida en Ajustes (si no hay, los discos USB)
        val mediaDir = com.superflix.app.App.prefs.musicDir.takeIf { it.isNotBlank() && File(it).exists() }
        if (mediaDir != null) walk(File(mediaDir), 0, walked)
        else drives.filter { it.removable }.mapNotNull { it.path }.map { File(it) }.filter { it.canRead() }.forEach { walk(it, 0, walked) }
        val seen = HashSet<String>()

        // 1) Carátulas: poster.jpg, folder.jpg, cover.jpg o <nombre>-poster.jpg (convención de Kodi/Plex)
        val posterByDir = HashMap<String, Uri>()
        val posterByBase = HashMap<String, Uri>()
        val photos = LinkedHashMap<String, MutableList<MediaFile>>()
        val imgUri = if (Build.VERSION.SDK_INT >= 29) MediaStore.Images.Media.getContentUri(MediaStore.VOLUME_EXTERNAL) else MediaStore.Images.Media.EXTERNAL_CONTENT_URI
        safeQuery(cr, imgUri, arrayOf("_id", "_display_name", "_data", "bucket_display_name", "date_added"), null, null, "date_added DESC")?.use { c ->
            val iId = c.getColumnIndex("_id"); val iName = c.getColumnIndex("_display_name"); val iData = c.getColumnIndex("_data")
            val iB = c.getColumnIndex("bucket_display_name"); val iAdd = c.getColumnIndex("date_added")
            while (c.moveToNext()) {
                val name = c.getString(iName) ?: continue
                val path = if (iData >= 0) c.getString(iData).orEmpty() else ""
                val uri = ContentUris.withAppendedId(imgUri, c.getLong(iId))
                seen += path
                val lower = name.lowercase()
                val base = lower.substringBeforeLast('.')
                val dir = path.substringBeforeLast('/', "")
                when {
                    base in setOf("poster", "folder", "cover", "movie", "show") -> posterByDir[dir] = uri
                    base.endsWith("-poster") || base.endsWith("-cover") -> posterByBase["$dir/${base.substringBeforeLast('-')}"] = uri
                    base == "fanart" || base.endsWith("-fanart") || base.startsWith("season") -> Unit
                    else -> {
                        val bucket = c.getString(iB) ?: "Fotos"
                        photos.getOrPut(bucket) { mutableListOf() }.add(
                            MediaFile(uri, name, base, bucket, path, 0, 0, c.getLong(iAdd), Kind.PHOTO)
                        )
                    }
                }
            }
        }

        walked.filter { kindOf(it.name) == Kind.PHOTO && it.path !in seen }.forEach { f ->
            val base = f.name.lowercase().substringBeforeLast('.')
            val dir = f.parent.orEmpty()
            val uri = Uri.fromFile(f)
            when {
                base in setOf("poster", "folder", "cover", "movie", "show") -> posterByDir[dir] = uri
                base.endsWith("-poster") || base.endsWith("-cover") -> posterByBase["$dir/${base.substringBeforeLast('-')}"] = uri
                base == "fanart" || base.endsWith("-fanart") || base.startsWith("season") -> Unit
                else -> {
                    val bucket = f.parentFile?.name ?: "Fotos"
                    photos.getOrPut(bucket) { mutableListOf() }.add(MediaFile(uri, f.name, base, bucket, f.path, 0, 0, f.lastModified() / 1000, Kind.PHOTO))
                }
            }
        }

        // 2) Vídeos
        val movies = ArrayList<MediaFile>(); val episodes = ArrayList<MediaFile>(); val others = ArrayList<MediaFile>()
        fun addVideo(uri: Uri, name: String, path: String, folder: String, dur: Long, size: Long, added: Long) {
            val base = name.substringBeforeLast('.')
            val dir = path.substringBeforeLast('/', "")
            val poster = posterByBase["$dir/${base.lowercase()}"] ?: posterByDir[dir]
            val ep = Naming.episode(base, path)
            val f = MediaFile(uri, name, base, folder, path, dur, size, added, Kind.VIDEO, poster = poster)
            when {
                ep != null -> {
                    val showPoster = posterByDir[Naming.showDir(path)] ?: poster
                    episodes += f.copy(kind = Kind.EPISODE, title = ep.title, show = ep.show, season = ep.season, episode = ep.episode, poster = showPoster)
                }
                dur == 0L || dur >= 20 * 60_000L -> {
                    val (t, y) = Naming.movie(base, dir.substringAfterLast('/'))
                    movies += f.copy(kind = Kind.MOVIE, title = t, year = y, duration = if (dur == 60_000L) 0 else dur)
                }
                else -> others += f.copy(title = Naming.pretty(base), duration = if (dur == 60_000L) 0 else dur)
            }
        }
        val vidUri = if (Build.VERSION.SDK_INT >= 29) MediaStore.Video.Media.getContentUri(MediaStore.VOLUME_EXTERNAL) else MediaStore.Video.Media.EXTERNAL_CONTENT_URI
        safeQuery(cr, vidUri, arrayOf("_id", "_display_name", "_data", "bucket_display_name", "duration", "_size", "date_added"), null, null, null)?.use { c ->
            val iId = c.getColumnIndex("_id"); val iName = c.getColumnIndex("_display_name"); val iData = c.getColumnIndex("_data")
            val iB = c.getColumnIndex("bucket_display_name"); val iDur = c.getColumnIndex("duration"); val iSize = c.getColumnIndex("_size"); val iAdd = c.getColumnIndex("date_added")
            while (c.moveToNext()) {
                val name = c.getString(iName) ?: continue
                val path = if (iData >= 0) c.getString(iData).orEmpty() else ""
                seen += path
                addVideo(ContentUris.withAppendedId(vidUri, c.getLong(iId)), name, path, c.getString(iB) ?: "",
                    if (iDur >= 0) c.getLong(iDur) else 0, if (iSize >= 0) c.getLong(iSize) else 0, c.getLong(iAdd))
            }
        }
        walked.filter { kindOf(it.name) == Kind.VIDEO && it.path !in seen }.forEach { f ->
            // Sin índice no sabemos la duración: los archivos pequeños van a "Otros vídeos".
            addVideo(Uri.fromFile(f), f.name, f.path, f.parentFile?.name ?: "", if (f.length() < 150L * 1024 * 1024) 60_000 else 0, f.length(), f.lastModified() / 1000)
        }
        val shows = episodes.groupBy { it.show!!.lowercase() }.map { (_, eps) ->
            val sorted = eps.sortedWith(compareBy({ it.season }, { it.episode }))
            Show(sorted.first().show!!, sorted.firstNotNullOfOrNull { it.poster }, sorted)
        }.sortedBy { it.name.lowercase() }

        // 3) Música
        val songs = ArrayList<MediaFile>()
        val audUri = if (Build.VERSION.SDK_INT >= 29) MediaStore.Audio.Media.getContentUri(MediaStore.VOLUME_EXTERNAL) else MediaStore.Audio.Media.EXTERNAL_CONTENT_URI
        safeQuery(cr, audUri, arrayOf("_id", "_display_name", "_data", "title", "artist", "album", "album_id", "duration", "track", "date_added", "bucket_display_name"),
            "duration > 30000", null, null)?.use { c ->
            val iId = c.getColumnIndex("_id"); val iName = c.getColumnIndex("_display_name"); val iData = c.getColumnIndex("_data")
            val iT = c.getColumnIndex("title"); val iAr = c.getColumnIndex("artist"); val iAl = c.getColumnIndex("album"); val iAlId = c.getColumnIndex("album_id")
            val iDur = c.getColumnIndex("duration"); val iTr = c.getColumnIndex("track"); val iAdd = c.getColumnIndex("date_added"); val iB = c.getColumnIndex("bucket_display_name")
            while (c.moveToNext()) {
                val name = c.getString(iName) ?: continue
                if (iData >= 0) seen += c.getString(iData).orEmpty()
                val artist = c.getString(iAr)?.takeIf { it.isNotBlank() && it != "<unknown>" } ?: "Artista desconocido"
                val folder = if (iB >= 0) c.getString(iB).orEmpty() else ""
                val album = c.getString(iAl)?.takeIf { it.isNotBlank() } ?: folder.ifBlank { "Sin álbum" }
                songs += MediaFile(
                    ContentUris.withAppendedId(audUri, c.getLong(iId)), name, c.getString(iT) ?: name.substringBeforeLast('.'), folder,
                    if (iData >= 0) c.getString(iData).orEmpty() else "", c.getLong(iDur), 0, c.getLong(iAdd), Kind.AUDIO,
                    artist = artist, album = album, albumId = c.getLong(iAlId), track = c.getInt(iTr) % 1000,
                )
            }
        }
        walked.filter { kindOf(it.name) == Kind.AUDIO && it.path !in seen }.forEach { f ->
            // Sin etiquetas leídas: álbum = carpeta, artista = carpeta superior (estructura Artista/Álbum/canción).
            val album = f.parentFile?.name ?: "Sin álbum"
            val artist = f.parentFile?.parentFile?.name?.takeIf { it.isNotBlank() && !it.contains(':') && it.length > 1 } ?: "Artista desconocido"
            val num = Regex("^(\\d{1,3})").find(f.name)?.value?.toIntOrNull() ?: 0
            songs += MediaFile(
                Uri.fromFile(f), f.name, Naming.pretty(f.name.substringBeforeLast('.').replace(Regex("^\\d{1,3}[\\s._-]+"), "")), album, f.path,
                0, f.length(), f.lastModified() / 1000, Kind.AUDIO, artist = artist, album = album, track = num, poster = posterByDir[f.parent.orEmpty()],
            )
        }
        // Que Android indexe lo encontrado a mano, para la próxima vez.
        val unindexed = walked.filter { it.path !in seen }.map { it.path }.take(3000)
        if (unindexed.isNotEmpty()) try { MediaScannerConnection.scanFile(ctx, unindexed.toTypedArray(), null) { _, _ -> } } catch (_: Exception) { }

        if (mediaDir != null) songs.retainAll { it.path.startsWith(mediaDir) }
        val albums = songs.groupBy { "${it.album}|${it.artist}".lowercase() }.map { (_, t) ->
            val s = t.sortedWith(compareBy({ it.track }, { it.fileName }))
            Album(s.first().album!!, s.first().artist!!, s.first().art, s)
        }.sortedBy { it.artist.lowercase() + it.name.lowercase() }

        val photosIn = if (mediaDir == null) photos else photos.mapValues { (_, l) -> l.filter { it.path.startsWith(mediaDir) } }.filterValues { it.isNotEmpty() }
        return Result(movies.sortedBy { it.title.lowercase() }, shows, others.sortedByDescending { it.added }, albums, songs, LinkedHashMap(photosIn), drives)
    }

    private fun readDrives(): List<Drive> = try {
        val sm = ctx.getSystemService(StorageManager::class.java)
        if (Build.VERSION.SDK_INT >= 24) sm.storageVolumes.map { v ->
            val dir = if (Build.VERSION.SDK_INT >= 30) v.directory?.path else null
            var free = 0L; var total = 0L
            if (dir != null) try { val st = StatFs(dir); free = st.availableBytes; total = st.totalBytes } catch (_: Exception) { }
            Drive(v.getDescription(ctx), v.isRemovable, free, total, dir)
        } else emptyList()
    } catch (e: Exception) { emptyList() }
}

/** Reconoce películas y episodios por el nombre del fichero o la carpeta. */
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
