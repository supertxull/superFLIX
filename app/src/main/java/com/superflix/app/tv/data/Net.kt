package com.superflix.app.tv.data

import com.superflix.app.tv.App
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.Request
import java.io.File
import java.io.InputStream
import java.util.zip.GZIPInputStream

object Net {
    /** ¿Hay conexión a internet de verdad (red validada)? */
    fun online(): Boolean = try {
        val cm = App.app.getSystemService(android.net.ConnectivityManager::class.java)
        if (android.os.Build.VERSION.SDK_INT >= 23) {
            val caps = cm.getNetworkCapabilities(cm.activeNetwork)
            caps != null && caps.hasCapability(android.net.NetworkCapabilities.NET_CAPABILITY_INTERNET) &&
                caps.hasCapability(android.net.NetworkCapabilities.NET_CAPABILITY_VALIDATED)
        } else {
            @Suppress("DEPRECATION") cm.activeNetworkInfo?.isConnected == true
        }
    } catch (e: Exception) { true }

    suspend fun text(url: String): String = withContext(Dispatchers.IO) {
        if (url.startsWith("file:")) return@withContext java.io.File(android.net.Uri.parse(url).path!!).readText()
        App.http.newCall(Request.Builder().url(url).build()).execute().use { r ->
            if (!r.isSuccessful) throw java.io.IOException("HTTP ${r.code}")
            val bytes = r.body!!.bytes()
            if (bytes.size > 2 && bytes[0] == 0x1f.toByte() && bytes[1] == 0x8b.toByte())
                GZIPInputStream(bytes.inputStream()).bufferedReader().readText()
            else String(bytes, Charsets.UTF_8)
        }
    }

    /** Descarga a fichero (para EPG grandes) y devuelve el fichero. */
    suspend fun download(url: String, dest: File): File = withContext(Dispatchers.IO) {
        App.http.newCall(Request.Builder().url(url).build()).execute().use { r ->
            if (!r.isSuccessful) throw java.io.IOException("HTTP ${r.code}")
            dest.parentFile?.mkdirs()
            val tmp = File(dest.path + ".tmp")
            tmp.outputStream().use { out -> r.body!!.byteStream().copyTo(out) }
            tmp.renameTo(dest)
            dest
        }
    }

    fun openMaybeGzip(f: File): InputStream {
        val head = f.inputStream().use { val b = ByteArray(2); it.read(b); b }
        val raw = f.inputStream().buffered()
        return if (head[0] == 0x1f.toByte() && head[1] == 0x8b.toByte()) GZIPInputStream(raw, 64 * 1024) else raw
    }
}
