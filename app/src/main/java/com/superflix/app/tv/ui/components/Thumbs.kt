package com.superflix.app.tv.ui.components

import android.graphics.Bitmap
import android.media.MediaMetadataRetriever
import android.net.Uri
import androidx.compose.runtime.Composable
import androidx.compose.runtime.produceState
import com.superflix.app.tv.App
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import java.io.File

/**
 * Carátulas sacadas de un fotograma del vídeo (cuando no hay poster.jpg).
 * Se generan una sola vez, de dos en dos, y se guardan en disco: el USB no se vuelve a leer en cada arranque.
 */
object Thumbs {
    private val sem = Semaphore(2)
    private val dir: File by lazy { File(App.app.cacheDir, "thumbs").apply { mkdirs() } }

    private fun fileFor(uri: Uri) = File(dir, Integer.toHexString(uri.toString().hashCode()) + ".jpg")

    suspend fun get(uri: Uri): File? = withContext(Dispatchers.IO) {
        val f = fileFor(uri)
        if (f.exists() && f.length() > 0) return@withContext f
        sem.withPermit {
            if (f.exists() && f.length() > 0) return@withPermit f
            val mmr = MediaMetadataRetriever()
            try {
                if (uri.scheme == "file") mmr.setDataSource(uri.path) else mmr.setDataSource(App.app, uri)
                val dur = mmr.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)?.toLongOrNull() ?: 0L
                val atMs = if (dur > 0) minOf(120_000L, dur / 10) else 60_000L
                val bmp = mmr.getFrameAtTime(atMs * 1000, MediaMetadataRetriever.OPTION_CLOSEST_SYNC) ?: return@withPermit null
                val w = 360
                val h = (bmp.height * w / bmp.width.coerceAtLeast(1)).coerceAtLeast(1)
                val small = Bitmap.createScaledBitmap(bmp, w, h, true)
                f.outputStream().use { small.compress(Bitmap.CompressFormat.JPEG, 80, it) }
                if (small !== bmp) bmp.recycle()
                small.recycle()
                f
            } catch (e: Exception) {
                null
            } finally {
                try { mmr.release() } catch (_: Exception) { }
            }
        }
    }
}

@Composable
fun rememberThumb(uri: Uri?): File? =
    produceState<File?>(null, uri) { value = uri?.let { Thumbs.get(it) } }.value
