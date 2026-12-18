package com.superflix.app.data

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.Settings
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.core.content.FileProvider
import com.superflix.app.App
import com.superflix.app.BuildConfig
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.io.File
import java.net.HttpURLConnection
import java.net.URL

/** Autoactualización desde las releases de GitHub (misma firma: se instala encima sin perder nada). */
class Updater(private val ctx: Context) {
    var available by mutableStateOf<Pair<Int, String>?>(null); private set
    var state by mutableStateOf(""); private set

    private fun open(url: String): HttpURLConnection {
        val c = URL(url).openConnection() as HttpURLConnection
        c.connectTimeout = 15_000; c.readTimeout = 30_000
        c.instanceFollowRedirects = true
        c.setRequestProperty("User-Agent", "superFLIX/${BuildConfig.VERSION_NAME}")
        return c
    }

    suspend fun check(): Boolean = withContext(Dispatchers.IO) {
        try {
            state = "Buscando actualizaciones…"
            val c = open("https://api.github.com/repos/supertxull/superFLIX/releases/latest")
            c.setRequestProperty("Accept", "application/vnd.github+json")
            val o = JSONObject(c.inputStream.bufferedReader().use { it.readText() })
            val num = o.optString("tag_name").removePrefix("build-").toIntOrNull() ?: 0
            var url = "https://github.com/supertxull/superFLIX/releases/latest/download/SuperFLIX.apk"
            o.optJSONArray("assets")?.let { a ->
                for (i in 0 until a.length()) {
                    val x = a.getJSONObject(i)
                    if (x.optString("name").endsWith(".apk")) url = x.optString("browser_download_url")
                }
            }
            App.prefs.lastUpdateCheck = System.currentTimeMillis()
            if (num > BuildConfig.VERSION_CODE) { available = num to url; state = "Nueva versión 1.0.$num disponible"; true }
            else { available = null; state = "Tienes la última versión (${BuildConfig.VERSION_NAME})"; false }
        } catch (e: Exception) { state = "No se pudo comprobar: ${e.message}"; false }
    }

    suspend fun downloadAndInstall() {
        val (_, url) = available ?: return
        try {
            if (!ctx.packageManager.canRequestPackageInstalls()) {
                state = "Permite a superFLIX instalar apps y vuelve a pulsar"
                ctx.startActivity(Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES, Uri.parse("package:${ctx.packageName}")).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                return
            }
            state = "Descargando…"
            val f = withContext(Dispatchers.IO) {
                var u = url
                var c = open(u)
                // GitHub redirige a otro dominio: seguir a mano por si acaso
                repeat(5) {
                    val code = c.responseCode
                    if (code in 300..399) { u = c.getHeaderField("Location"); c.disconnect(); c = open(u) } else return@repeat
                }
                val dest = File(ctx.cacheDir, "updates/SuperFLIX.apk")
                dest.parentFile?.mkdirs()
                c.inputStream.use { inp -> dest.outputStream().use { inp.copyTo(it) } }
                dest
            }
            state = "Instalando…"
            val uri = FileProvider.getUriForFile(ctx, "${ctx.packageName}.files", f)
            ctx.startActivity(
                Intent(Intent.ACTION_VIEW).setDataAndType(uri, "application/vnd.android.package-archive")
                    .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)
            )
        } catch (e: Exception) { state = "Error al actualizar: ${e.message}" }
    }
}
