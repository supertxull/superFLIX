package com.superflix.app

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import com.superflix.app.ui.Nav
import com.superflix.app.ui.Root
import com.superflix.app.ui.Screen
import com.superflix.app.ui.SuperTheme
import com.superflix.app.ui.Toast
import kotlinx.coroutines.launch

class MainActivity : ComponentActivity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent { SuperTheme { Root() } }
        if (Build.VERSION.SDK_INT >= 33 && checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) {
            try { requestPermissions(arrayOf(Manifest.permission.POST_NOTIFICATIONS), 1) } catch (_: Exception) { }
        }
        handle(intent)
        // Buscar actualización como mucho cada 12 horas
        if (System.currentTimeMillis() - App.prefs.lastUpdateCheck > 12 * 3600_000L) App.scope.launch { App.updater.check() }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        handle(intent)
    }

    /** Abrir un enlace magnet o un archivo .torrent con superFLIX. */
    private fun handle(i: Intent?) {
        if (i?.action != Intent.ACTION_VIEW) return
        val uri = i.data ?: return
        val id = if (uri.scheme.equals("magnet", true)) App.engine.addMagnet(uri.toString())
        else try {
            val bytes = contentResolver.openInputStream(uri)?.use { it.readBytes() }
            if (bytes == null) null else App.engine.addTorrentBytes(bytes, uri.lastPathSegment?.substringAfterLast('/')?.removeSuffix(".torrent") ?: "Archivo .torrent")
        } catch (e: Exception) { Toast.show("No se pudo abrir el archivo .torrent"); null }
        if (id != null) Nav.go(Screen.Pick(id))
    }

    override fun onStart() {
        super.onStart()
        App.visible = true
        val ps = com.superflix.app.engine.PhoneServer
        // Al abrir superFLIX (o volver tras más de 30 s fuera) el código cambia: hay que volver a escanear.
        // Volver del reproductor no cuenta.
        if (leftAt == 0L || System.currentTimeMillis() - leftAt > 30_000) ps.newCode()
        leftAt = -1L
        // La página del móvil (y su QR) se enciende sola al abrir superFLIX
        ps.start()
    }

    override fun onStop() {
        super.onStop()
        App.visible = false
        // Si lo que tapa la pantalla es nuestro reproductor, no cuenta como salir de superFLIX
        if (!PlayerActivity.open) leftAt = System.currentTimeMillis()
    }

    companion object {
        /** Cuándo se salió de superFLIX (0 = nunca abierta en este proceso; -1 = está abierta). */
        private var leftAt = 0L
    }
}
