package com.superflix.app

import android.graphics.Color
import android.graphics.drawable.GradientDrawable
import android.net.Uri
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.view.Gravity
import android.view.KeyEvent
import android.view.View
import android.view.WindowManager
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.ProgressBar
import android.widget.TextView
import androidx.activity.ComponentActivity
import org.videolan.libvlc.LibVLC
import org.videolan.libvlc.Media
import org.videolan.libvlc.MediaPlayer
import org.videolan.libvlc.util.VLCVideoLayout
import java.io.File

/**
 * Reproductor de reserva con VLC (libVLC, LGPL): lee prácticamente cualquier vídeo
 * (AVI/Xvid, H.264 10 bits, MPEG-2, VC-1, WMV, DTS, TrueHD, subtítulos PGS/ASS…).
 * Mando: OK = pausa · ←/→ = −10 s / +30 s · ↑ = cambiar audio · ↓ = cambiar subtítulos · ATRÁS = salir.
 */
class VlcPlayerActivity : ComponentActivity() {
    private var vlc: LibVLC? = null
    private var mp: MediaPlayer? = null
    private lateinit var layout: VLCVideoLayout
    private lateinit var bar: LinearLayout
    private lateinit var titleView: TextView
    private lateinit var timeView: TextView
    private lateinit var progress: ProgressBar
    private lateinit var msg: TextView
    private val ui = Handler(Looper.getMainLooper())
    private var path = ""
    private var startAt = 0L
    private var started = false
    private var lastTime = 0L
    private var lastLength = 0L

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        PlayerActivity.open = true
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        path = intent.getStringExtra("path") ?: run { finish(); return }
        val title = intent.getStringExtra("title") ?: File(path).nameWithoutExtension

        val root = FrameLayout(this).apply { setBackgroundColor(Color.BLACK); keepScreenOn = true }
        layout = VLCVideoLayout(this)
        root.addView(layout, FrameLayout.LayoutParams(-1, -1))

        val dp = resources.displayMetrics.density
        bar = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding((32 * dp).toInt(), (18 * dp).toInt(), (32 * dp).toInt(), (22 * dp).toInt())
            background = GradientDrawable(GradientDrawable.Orientation.BOTTOM_TOP, intArrayOf(0xE6000000.toInt(), 0x00000000))
        }
        titleView = TextView(this).apply { text = title; setTextColor(Color.WHITE); textSize = 18f; maxLines = 1 }
        progress = ProgressBar(this, null, android.R.attr.progressBarStyleHorizontal).apply {
            max = 1000; progressTintList = android.content.res.ColorStateList.valueOf(0xFFE50914.toInt())
        }
        timeView = TextView(this).apply { setTextColor(0xFFCCCCCC.toInt()); textSize = 13f }
        val hint = TextView(this).apply {
            text = "OK pausa · ←/→ −10 s / +30 s · ↑ audio · ↓ subtítulos · reproductor VLC"
            setTextColor(0xFF888888.toInt()); textSize = 11f
        }
        bar.addView(titleView); bar.addView(progress, LinearLayout.LayoutParams(-1, (10 * dp).toInt()).apply { topMargin = (8 * dp).toInt() })
        bar.addView(timeView); bar.addView(hint)
        root.addView(bar, FrameLayout.LayoutParams(-1, -2, Gravity.BOTTOM))

        msg = TextView(this).apply {
            setTextColor(Color.WHITE); textSize = 16f; visibility = View.GONE
            setPadding((18 * dp).toInt(), (10 * dp).toInt(), (18 * dp).toInt(), (10 * dp).toInt())
            background = GradientDrawable().apply { setColor(0xCC000000.toInt()); cornerRadius = 12 * dp }
        }
        root.addView(msg, FrameLayout.LayoutParams(-2, -2, Gravity.TOP or Gravity.CENTER_HORIZONTAL).apply { topMargin = (32 * dp).toInt() })
        setContentView(root)

        val opts = arrayListOf("--audio-time-stretch", "--avcodec-skiploopfilter=1", "--subsdec-encoding=Windows-1252", "--sub-language=spa,es,esp,spanish", "--audio-language=spa,es,esp,spanish")
        val lib = LibVLC(this, opts)
        vlc = lib
        val p = MediaPlayer(lib)
        mp = p
        p.attachViews(layout, null, true, false)

        val m = Media(lib, Uri.fromFile(File(path)))
        m.setHWDecoderEnabled(true, false)
        p.setMedia(m)
        m.release()

        startAt = App.prefs.position(path)
        p.setEventListener { ev ->
            when (ev.type) {
                MediaPlayer.Event.Playing -> {
                    if (!started) {
                        started = true
                        if (startAt > 0) p.setTime(startAt)
                        addExternalSubs(p)
                    }
                }
                MediaPlayer.Event.TimeChanged -> { lastTime = p.time; if (p.length > 0) lastLength = p.length }
                MediaPlayer.Event.EndReached -> { App.prefs.setPosition(path, 0); lastTime = 0; finish() }
                MediaPlayer.Event.EncounteredError -> {
                    com.superflix.app.data.Diag.step("VLC: error al reproducir ${File(path).name}")
                    com.superflix.app.ui.Toast.show("Ni siquiera VLC puede abrir este archivo. ¿Está completo?")
                    finish()
                }
            }
        }
        p.play()
        showBar()
        ui.post(tick)
    }

    private val tick = object : Runnable {
        override fun run() {
            val p = mp ?: return
            val len = p.length
            val t = p.time
            if (len > 0) progress.progress = ((t * 1000) / len).toInt()
            timeView.text = "${fmt(t)} / ${fmt(len)}" + if (!p.isPlaying && started) "   ⏸ En pausa" else ""
            ui.postDelayed(this, 500)
        }
    }

    private val hideBar = Runnable { if (mp?.isPlaying == true) bar.visibility = View.GONE }
    private fun showBar() { bar.visibility = View.VISIBLE; ui.removeCallbacks(hideBar); ui.postDelayed(hideBar, 3500) }
    private val hideMsg = Runnable { msg.visibility = View.GONE }
    private fun say(s: String) { msg.text = s; msg.visibility = View.VISIBLE; ui.removeCallbacks(hideMsg); ui.postDelayed(hideMsg, 2500) }

    private fun fmt(ms: Long): String {
        if (ms <= 0) return "0:00"
        val s = ms / 1000
        return if (s >= 3600) "%d:%02d:%02d".format(s / 3600, (s / 60) % 60, s % 60) else "%d:%02d".format(s / 60, s % 60)
    }

    /** Subtítulos externos junto al vídeo: mismo nombre (.srt/.vtt/.ass) o carpeta "Subs". */
    private fun addExternalSubs(p: MediaPlayer) {
        val f = File(path)
        val dir = f.parentFile ?: return
        val base = f.nameWithoutExtension.lowercase()
        val ext = setOf("srt", "vtt", "ass", "ssa", "sub")
        val near = dir.listFiles().orEmpty().filter { it.extension.lowercase() in ext && it.name.lowercase().startsWith(base) }
        val subDir = dir.listFiles().orEmpty().firstOrNull { it.isDirectory && it.name.lowercase() in setOf("subs", "subtitles", "subtitulos") }
        val inSub = subDir?.listFiles().orEmpty().filter { it.extension.lowercase() in ext }
        (near + inSub).take(8).forEachIndexed { i, s ->
            try { p.addSlave(org.videolan.libvlc.interfaces.IMedia.Slave.Type.Subtitle, Uri.fromFile(s), i == 0) } catch (_: Exception) { }
        }
    }

    private fun cycleAudio() {
        val p = mp ?: return
        val tracks = p.audioTracks?.filter { it.id >= 0 }.orEmpty()
        if (tracks.isEmpty()) { say("Sin pistas de audio"); return }
        val i = tracks.indexOfFirst { it.id == p.audioTrack }
        val next = tracks[(i + 1) % tracks.size]
        p.setAudioTrack(next.id)
        say("Audio: ${next.name}")
    }

    private fun cycleSubs() {
        val p = mp ?: return
        val tracks = p.spuTracks.orEmpty().toList()   // incluye «Desactivar» (id −1)
        if (tracks.size <= 1) { say("Sin subtítulos"); return }
        val i = tracks.indexOfFirst { it.id == p.spuTrack }
        val next = tracks[(i + 1) % tracks.size]
        p.setSpuTrack(next.id)
        say(if (next.id < 0) "Subtítulos: desactivados" else "Subtítulos: ${next.name}")
    }

    override fun dispatchKeyEvent(event: KeyEvent): Boolean {
        val p = mp ?: return super.dispatchKeyEvent(event)
        if (event.action != KeyEvent.ACTION_DOWN) return when (event.keyCode) {
            KeyEvent.KEYCODE_BACK -> super.dispatchKeyEvent(event)
            else -> true
        }
        when (event.keyCode) {
            KeyEvent.KEYCODE_DPAD_LEFT, KeyEvent.KEYCODE_MEDIA_REWIND -> { p.setTime((p.time - 10_000).coerceAtLeast(0)); showBar() }
            KeyEvent.KEYCODE_DPAD_RIGHT, KeyEvent.KEYCODE_MEDIA_FAST_FORWARD -> {
                val len = p.length
                p.setTime(if (len > 0) (p.time + 30_000).coerceAtMost(len - 1000) else p.time + 30_000)
                showBar()
            }
            KeyEvent.KEYCODE_DPAD_CENTER, KeyEvent.KEYCODE_ENTER, KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE, KeyEvent.KEYCODE_SPACE -> {
                if (p.isPlaying) p.pause() else p.play(); showBar()
            }
            KeyEvent.KEYCODE_MEDIA_PLAY -> { p.play(); showBar() }
            KeyEvent.KEYCODE_MEDIA_PAUSE -> { p.pause(); showBar() }
            KeyEvent.KEYCODE_DPAD_UP -> cycleAudio()
            KeyEvent.KEYCODE_DPAD_DOWN -> cycleSubs()
            KeyEvent.KEYCODE_BACK -> return super.dispatchKeyEvent(event)
            else -> { showBar(); return super.dispatchKeyEvent(event) }
        }
        return true
    }

    private fun savePos() {
        if (!started) return
        val d = lastLength
        val pos = lastTime
        if (d > 0) App.prefs.setDuration(path, d)
        // Si quedan menos de 3 minutos, se considera vista
        App.prefs.setPosition(path, if (d > 0 && d - pos < 180_000) 0 else pos)
    }

    override fun onPause() { super.onPause(); savePos(); mp?.pause() }

    override fun onDestroy() {
        PlayerActivity.open = false
        ui.removeCallbacksAndMessages(null)
        savePos()
        mp?.let { it.setEventListener(null); it.stop(); it.detachViews(); it.release() }
        mp = null
        vlc?.release(); vlc = null
        super.onDestroy()
    }
}
