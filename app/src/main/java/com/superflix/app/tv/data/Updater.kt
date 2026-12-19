package com.superflix.app.tv.data

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.core.content.FileProvider
import com.superflix.app.tv.App
import com.superflix.app.BuildConfig
import org.json.JSONObject
import java.io.File

/** Autoactualización desde las releases de GitHub (misma firma: se instala encima sin perder nada). */
class Updater(private val ctx: Context) {
    var available by mutableStateOf<Pair<Int, String>?>(null); private set
    var state by mutableStateOf(""); private set

    suspend fun check(): Boolean {
        return try {
            state = "Buscando actualizaciones…"
            val o = JSONObject(Net.text("https://api.github.com/repos/supertxull/superTV/releases/latest"))
            val tag = o.optString("tag_name")
            val num = tag.removePrefix("build-").toIntOrNull() ?: 0
            val assets = o.optJSONArray("assets")
            var url = "https://github.com/supertxull/superTV/releases/latest/download/SuperTV.apk"
            if (assets != null) for (i in 0 until assets.length()) {
                val a = assets.getJSONObject(i)
                if (a.optString("name").endsWith(".apk")) url = a.optString("browser_download_url")
            }
            App.prefs.lastUpdateCheck = System.currentTimeMillis()
            if (num > BuildConfig.VERSION_CODE) { available = num to url; state = "Nueva versión 1.0.$num disponible"; true }
            else { available = null; state = "Tienes la última versión (${BuildConfig.VERSION_NAME})"; false }
        } catch (e: Exception) { state = "No se pudo comprobar: ${e.message}"; false }
    }

    suspend fun downloadAndInstall() {
        val (_, url) = available ?: return
        try {
            if (Build.VERSION.SDK_INT >= 26 && !ctx.packageManager.canRequestPackageInstalls()) {
                state = "Permite a superTV instalar apps y vuelve a pulsar"
                ctx.startActivity(Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES, Uri.parse("package:${ctx.packageName}")).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                return
            }
            state = "Descargando…"
            val f = Net.download(url, File(ctx.cacheDir, "updates/SuperTV.apk"))
            state = "Instalando…"
            val uri = if (Build.VERSION.SDK_INT >= 24) FileProvider.getUriForFile(ctx, "${ctx.packageName}.files", f) else Uri.fromFile(f)
            val i = Intent(Intent.ACTION_VIEW).setDataAndType(uri, "application/vnd.android.package-archive")
                .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)
            ctx.startActivity(i)
        } catch (e: Exception) { state = "Error al actualizar: ${e.message}" }
    }
}
