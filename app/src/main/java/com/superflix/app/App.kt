package com.superflix.app

import android.app.Application
import android.app.PendingIntent
import android.content.Intent
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.superflix.app.data.Download
import com.superflix.app.data.Prefs
import com.superflix.app.data.Storage
import com.superflix.app.data.Updater
import com.superflix.app.engine.TorrentEngine
import com.superflix.app.engine.TorrentService
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob

class App : Application(), coil.ImageLoaderFactory {
    override fun newImageLoader(): coil.ImageLoader = com.superflix.app.tv.TvInit.imageLoader(this)

    override fun onCreate() {
        super.onCreate()
        inst = this
        com.superflix.app.data.Diag.install(this)
        prefs = Prefs(this)
        if (prefs.saveDir.isBlank()) prefs.chooseSaveDir(Storage.defaultDir(this).absolutePath)
        updater = Updater(this)
        // La parte de TV (antes superTV): canales, radio, música y fotos, reproductor
        com.superflix.app.tv.TvInit.init(this)
        TorrentService.channels(this)
        engine = TorrentEngine(this)
        engine.start()
    }

    companion object {
        lateinit var inst: App; private set
        lateinit var prefs: Prefs; private set
        lateinit var engine: TorrentEngine; private set
        lateinit var updater: Updater; private set
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)

        /** ¿Está superFLIX en pantalla? */
        var visible = false

        /** Descarga recién terminada que aún no has visto (se muestra un aviso en la tele). */
        var finishedNotice by mutableStateOf<Download?>(null)

        fun playerClass(): Class<*> = if (prefs.vlcAlways) VlcPlayerActivity::class.java else PlayerActivity::class.java

        fun playIntent(d: Download, path: String? = null): Intent? {
            val f = path ?: d.videos.firstOrNull()?.let { d.fileOf(it).absolutePath } ?: return null
            return Intent(inst, playerClass()).putExtra("path", f).putExtra("title", d.name)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }

        /** Reproduce un archivo cualquiera (de la biblioteca). */
        fun playFile(path: String, title: String) {
            try {
                inst.startActivity(Intent(inst, playerClass()).putExtra("path", path).putExtra("title", title).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
            } catch (_: Exception) { }
        }

        fun play(d: Download, path: String? = null): Boolean {
            val i = playIntent(d, path) ?: run { com.superflix.app.ui.Toast.show("No hay ningún vídeo en esta descarga"); return false }
            return try { inst.startActivity(i); true } catch (_: Exception) { false }
        }

        /** Lo llama el motor al terminar una descarga. */
        fun onFinished(d: Download) {
            val pi = PendingIntent.getActivity(
                inst, d.hash.hashCode(), playIntent(d) ?: Intent(inst, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
                PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
            )
            TorrentService.notifyDone(inst, d.name, pi)
            com.superflix.app.data.Library.scan(inst)
            val canAuto = d.autoPlay && d.videos.isNotEmpty()
            when {
                canAuto && visible && !PlayerActivity.open -> play(d)
                // Con la app cerrada, Android solo deja abrir el reproductor si tiene "Mostrar sobre otras apps"
                canAuto && !visible && Storage.canDrawOverlays(inst) -> if (!play(d)) finishedNotice = d
                else -> finishedNotice = d
            }
        }
    }
}
