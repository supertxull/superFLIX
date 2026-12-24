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
        window.addFlags(android.view.WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        setContent { SuperTheme { Root(finish = { finish() }) } }
        if (Build.VERSION.SDK_INT >= 33 && checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) {
            try { requestPermissions(arrayOf(Manifest.permission.POST_NOTIFICATIONS), 1) } catch (_: Exception) { }
        }
        handle(intent)
        // Arranque escalonado: la biblioteca se revisa cuando la portada ya está a la vista
        com.superflix.app.data.Library.scan(this, 2_500)
        // Volver a buscar vídeos al conectar o quitar un disco USB
        val f = android.content.IntentFilter().apply {
            addAction(Intent.ACTION_MEDIA_MOUNTED); addAction(Intent.ACTION_MEDIA_UNMOUNTED); addAction(Intent.ACTION_MEDIA_EJECT)
            addDataScheme("file")
        }
        androidx.core.content.ContextCompat.registerReceiver(this, usb, f, androidx.core.content.ContextCompat.RECEIVER_EXPORTED)
        // Buscar actualización como mucho cada 12 horas
        if (System.currentTimeMillis() - App.prefs.lastUpdateCheck > 12 * 3600_000L) App.scope.launch { App.updater.check() }
    }

    private val usb = object : android.content.BroadcastReceiver() {
        override fun onReceive(context: android.content.Context, intent: Intent) {
            App.scope.launch { kotlinx.coroutines.delay(3000); com.superflix.app.data.Library.scan(this@MainActivity) }
            if (intent.action == Intent.ACTION_MEDIA_MOUNTED) Toast.show("Disco conectado: organizando tu contenido…")
            com.superflix.app.tv.App.scope.launch { kotlinx.coroutines.delay(5000); com.superflix.app.tv.App.library.scan() }
        }
    }

    override fun onDestroy() {
        try { unregisterReceiver(usb) } catch (_: Exception) { }
        super.onDestroy()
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
        // Parte de TV: reanudar lo que se estaba viendo
        val tv = com.superflix.app.tv.App
        val wasBackground = tv.player.inBackground
        tv.player.inBackground = false
        if (wasBackground) tv.scope.launch { tv.library.scan() }
        val tnav = com.superflix.app.tv.ui.Nav
        when (tnav.top) {
            is com.superflix.app.tv.ui.Overlay.Live -> tv.player.retry()
            is com.superflix.app.tv.ui.Overlay.Local -> tv.player.video.play()
            else -> if (tnav.tab == com.superflix.app.tv.ui.Tab.LIVE && tv.player.channel != null) tv.player.retry()
        }
        val ps = com.superflix.app.engine.PhoneServer
        // Al abrir superFLIX (o volver tras más de 30 s fuera) el código cambia: hay que volver a escanear.
        // Volver del reproductor no cuenta.
        // Volver de «Abrir con…» (otro reproductor) tampoco cuenta, hasta 6 horas.
        val away = System.currentTimeMillis() - leftAt
        val fromOther = externalPlayer && away < 6 * 3600_000L
        externalPlayer = false
        // leftAt = -1: lo que tapaba la pantalla era nuestro reproductor (antes el código cambiaba igualmente por error)
        if (leftAt == 0L || (leftAt > 0L && away > 30_000 && !fromOther)) ps.newCode()
        leftAt = -1L
        // Al volver (por ejemplo tras conceder el permiso de archivos), refrescar la biblioteca si hace rato
        if (System.currentTimeMillis() - com.superflix.app.data.Library.lastScan > 120_000) com.superflix.app.data.Library.scan(this)
        // La página del móvil (y su QR) se enciende sola al abrir superFLIX
        ps.start()
    }

    override fun onStop() {
        super.onStop()
        App.visible = false
        val tv = com.superflix.app.tv.App
        tv.player.pauseVideo()
        // Al salir se vuelve a bloquear el contenido protegido con PIN
        if (com.superflix.app.tv.ui.components.Parental.unlocked) {
            com.superflix.app.tv.ui.components.Parental.unlocked = false
            val tnav = com.superflix.app.tv.ui.Nav
            if (tnav.top is com.superflix.app.tv.ui.Overlay.Live && tv.player.channel?.let { tv.prefs.isLocked(it.category, false) } == true) { tv.player.stopVideo(); tnav.pop() }
        }
        // Si lo que tapa la pantalla es nuestro reproductor, no cuenta como salir de superFLIX
        if (!PlayerActivity.open) leftAt = System.currentTimeMillis()
    }

    companion object {
        /** Cuándo se salió de superFLIX (0 = nunca abierta en este proceso; -1 = está abierta). */
        private var leftAt = 0L
        /** Se ha abierto un vídeo en otro reproductor con «Abrir con…». */
        var externalPlayer = false
    }
}
