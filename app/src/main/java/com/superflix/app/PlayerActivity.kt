package com.superflix.app

import android.net.Uri
import android.os.Bundle
import android.view.KeyEvent
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.annotation.OptIn
import androidx.media3.common.util.UnstableApi
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.MimeTypes
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.exoplayer.DefaultRenderersFactory
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.ui.PlayerView
import java.io.File

/**
 * Reproductor a pantalla completa (Media3/ExoPlayer, el mismo de superTV).
 * Mando: OK = pausa/menú · ←/→ = −10 s / +30 s · ATRÁS = salir. Recuerda dónde te quedaste.
 */
@OptIn(UnstableApi::class)
class PlayerActivity : ComponentActivity() {
    private var player: ExoPlayer? = null
    private lateinit var view: PlayerView
    private var path = ""

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        open = true
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        path = intent.getStringExtra("path") ?: run { finish(); return }
        view = PlayerView(this).apply {
            setShowSubtitleButton(true)
            controllerShowTimeoutMs = 3500
            keepScreenOn = true
        }
        setContentView(view)

        val rf = com.superflix.app.data.Renderers.create(this)
        val p = ExoPlayer.Builder(this, rf).setSeekBackIncrementMs(10_000).setSeekForwardIncrementMs(30_000).build()
        player = p
        view.player = p

        val file = File(path)
        val subs = subtitlesFor(file).map { s ->
            MediaItem.SubtitleConfiguration.Builder(Uri.fromFile(s))
                .setMimeType(if (s.extension.equals("vtt", true)) MimeTypes.TEXT_VTT else if (s.extension.lowercase() in setOf("ass", "ssa")) MimeTypes.TEXT_SSA else MimeTypes.APPLICATION_SUBRIP)
                .setLanguage("es").setLabel(s.nameWithoutExtension).setSelectionFlags(C.SELECTION_FLAG_DEFAULT)
                .build()
        }
        p.setMediaItem(MediaItem.Builder().setUri(Uri.fromFile(file)).setSubtitleConfigurations(subs).build())
        val pos = App.prefs.position(path)
        if (pos > 0) p.seekTo(pos)
        p.addListener(object : Player.Listener {
            override fun onPlayerError(error: PlaybackException) {
                val fmts = player?.currentTracks?.groups?.joinToString(" | ") { g -> (0 until g.length).joinToString { i -> g.getTrackFormat(i).let { f -> "${f.sampleMimeType} ${f.codecs ?: ""}" } } }
                com.superflix.app.data.Diag.step("Reproductor: ${error.errorCodeName} · ${error.cause?.message ?: ""} · pistas: $fmts · ${File(path).name}")
                toVlc("${error.errorCodeName}")
            }
            override fun onTracksChanged(tracks: androidx.media3.common.Tracks) {
                // Pista de audio o vídeo que ExoPlayer no sabe leer: en vez de verlo mudo o sin imagen, pasamos a VLC
                for (t in listOf(C.TRACK_TYPE_AUDIO, C.TRACK_TYPE_VIDEO)) {
                    if (tracks.containsType(t) && !tracks.isTypeSupported(t)) { toVlc(if (t == C.TRACK_TYPE_AUDIO) "audio no compatible" else "vídeo no compatible"); return }
                }
            }
            override fun onPlaybackStateChanged(state: Int) {
                if (state == Player.STATE_ENDED) { App.prefs.setPosition(path, 0); finish() }
            }
        })
        p.prepare()
        p.playWhenReady = true
    }

    private var switched = false
    /** Abre el mismo archivo con VLC, en el punto donde estaba. */
    private fun toVlc(why: String) {
        if (switched) return
        switched = true
        com.superflix.app.data.Diag.step("Reproductor: paso a VLC ($why) · ${File(path).name}")
        savePos()
        player?.stop()
        com.superflix.app.ui.Toast.show("Abriendo con VLC…")
        startActivity(android.content.Intent(this, VlcPlayerActivity::class.java).putExtra("path", path).putExtra("title", intent.getStringExtra("title")))
        finish()
    }

    /** Subtítulos externos junto al vídeo: mismo nombre (.srt/.vtt/.ass) o carpeta "Subs". */
    private fun subtitlesFor(f: File): List<File> {
        val dir = f.parentFile ?: return emptyList()
        val base = f.nameWithoutExtension.lowercase()
        val ext = setOf("srt", "vtt", "ass", "ssa")
        val near = dir.listFiles().orEmpty().filter { it.extension.lowercase() in ext && it.name.lowercase().startsWith(base) }
        val subDir = dir.listFiles().orEmpty().firstOrNull { it.isDirectory && it.name.lowercase() in setOf("subs", "subtitles", "subtitulos") }
        val inSub = subDir?.listFiles().orEmpty().filter { it.extension.lowercase() in ext }
        return (near + inSub).take(8)
    }

    override fun dispatchKeyEvent(event: KeyEvent): Boolean {
        val p = player ?: return super.dispatchKeyEvent(event)
        if (event.action == KeyEvent.ACTION_DOWN && !view.isControllerFullyVisible) {
            when (event.keyCode) {
                KeyEvent.KEYCODE_DPAD_LEFT, KeyEvent.KEYCODE_MEDIA_REWIND -> { p.seekBack(); view.showController(); return true }
                KeyEvent.KEYCODE_DPAD_RIGHT, KeyEvent.KEYCODE_MEDIA_FAST_FORWARD -> { p.seekForward(); view.showController(); return true }
                KeyEvent.KEYCODE_DPAD_CENTER, KeyEvent.KEYCODE_ENTER -> { if (p.isPlaying) p.pause() else p.play(); view.showController(); return true }
            }
        }
        return super.dispatchKeyEvent(event)
    }

    private fun savePos() {
        val p = player ?: return
        if (p.duration <= 0 && switched) return
        val d = p.duration
        val pos = p.currentPosition
        App.prefs.setDuration(path, d)
        // Si quedan menos de 3 minutos, se considera vista
        App.prefs.setPosition(path, if (d > 0 && d - pos < 180_000) 0 else pos)
    }

    override fun onPause() { super.onPause(); savePos(); player?.pause() }

    override fun onDestroy() {
        if (!switched) open = false
        savePos()
        player?.release(); player = null
        super.onDestroy()
    }

    companion object { @Volatile var open = false }
}
