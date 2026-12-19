package com.superflix.app.tv.player

import android.content.Context
import androidx.annotation.OptIn
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import androidx.media3.common.MimeTypes
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.okhttp.OkHttpDataSource
import androidx.media3.exoplayer.DefaultLoadControl
import androidx.media3.exoplayer.DefaultRenderersFactory
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory
import androidx.media3.exoplayer.source.MediaSource
import com.superflix.app.tv.App
import com.superflix.app.tv.data.Channel
import com.superflix.app.tv.data.MediaFile
import com.superflix.app.tv.data.StreamRef
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/**
 * Dos reproductores: uno para vídeo (TV y disco) y otro para audio (radio y música),
 * para poder navegar por la app mientras suena la radio.
 * Si una emisión falla o se queda cargando, salta sola a la siguiente fuente del mismo canal.
 */
@OptIn(UnstableApi::class)
class PlayerManager(private val ctx: Context) {

    val video: ExoPlayer = build(true)
    val audio: ExoPlayer = build(false)

    var channel by mutableStateOf<Channel?>(null); private set
    var local by mutableStateOf<MediaFile?>(null); private set
    var radio by mutableStateOf<Channel?>(null); private set
    var queue by mutableStateOf<List<MediaFile>>(emptyList()); private set
    var queueIndex by mutableStateOf(0); private set
    var songs by mutableStateOf<List<MediaFile>>(emptyList()); private set
    var songIndex by mutableStateOf(0); private set
    var status by mutableStateOf(""); private set
    var error by mutableStateOf<String?>(null); private set
    var radioTitle by mutableStateOf<String?>(null); private set
    var audioPlaying by mutableStateOf(false); private set
    var videoPlaying by mutableStateOf(false); private set
    var buffering by mutableStateOf(false); private set

    private var attempts: List<Pair<StreamRef, Boolean>> = emptyList()
    private var attempt = 0
    private var watchdog: Job? = null
    /** La emisión actual llegó a sonar: un fallo después es un corte, no un canal caído. */
    private var playedOk = false
    private var retriedSame = false
    /** superFLIX está en segundo plano: no arrancar nada que suene. */
    var inBackground = false

    private fun build(isVideo: Boolean): ExoPlayer {
        val rf = DefaultRenderersFactory(ctx).setEnableDecoderFallback(true)
            .setExtensionRendererMode(DefaultRenderersFactory.EXTENSION_RENDERER_MODE_PREFER)
        val lc = DefaultLoadControl.Builder().setBufferDurationsMs(15_000, 50_000, 1_500, 3_000).build()
        return ExoPlayer.Builder(ctx, rf).setLoadControl(lc).build().apply {
            setAudioAttributes(
                AudioAttributes.Builder().setUsage(C.USAGE_MEDIA).setContentType(if (isVideo) C.AUDIO_CONTENT_TYPE_MOVIE else C.AUDIO_CONTENT_TYPE_MUSIC).build(),
                true,
            )
            setHandleAudioBecomingNoisy(true)
            addListener(object : Player.Listener {
                override fun onPlayerError(e: PlaybackException) { if (isVideo) onVideoError(e) else onAudioError() }
                override fun onIsPlayingChanged(isPlaying: Boolean) {
                    if (isVideo) videoPlaying = isPlaying else audioPlaying = isPlaying
                    if (isVideo && isPlaying) {
                        error = null; status = ""; watchdog?.cancel()
                        playedOk = true; retriedSame = false
                        channel?.let { if (App.prefs.isDead(it.id)) App.prefs.setDead(mapOf(it.id to false)) }
                    }
                }
                override fun onPlaybackStateChanged(state: Int) {
                    if (isVideo) buffering = state == Player.STATE_BUFFERING
                }
                override fun onMediaMetadataChanged(m: MediaMetadata) {
                    if (!isVideo) {
                        val t = listOfNotNull(m.artist?.toString(), m.title?.toString()).joinToString(" - ").trim()
                        radioTitle = t.ifBlank { null }
                    }
                }
                override fun onMediaItemTransition(item: MediaItem?, reason: Int) {
                    if (!isVideo && radio == null) songIndex = currentMediaItemIndex
                }
            })
        }
    }

    // ---------- TV en directo ----------
    /** preview = vista previa en TV en directo: no cuenta como "reciente". */
    fun playChannel(c: Channel, preview: Boolean = false) {
        if (!preview) App.prefs.pushRecent(c.id)
        if (channel?.id == c.id && video.playbackState != Player.STATE_IDLE && error == null) { video.play(); return }
        channel = c; local = null; error = null
        attempts = c.streams.flatMap { s -> if (forcedType(s.url) == null) listOf(s to true, s to false) else listOf(s to false) }
        attempt = 0; playedOk = false; retriedSame = false
        startAttempt()
    }

    fun retry() { channel?.let { val c = it; channel = null; playChannel(c, preview = true) } }

    /** Al pasar a segundo plano: pausa y no deja que el vigilante vuelva a arrancar el canal. */
    fun pauseVideo() {
        inBackground = true
        watchdog?.cancel()
        saveLocalPosition()
        video.pause()
    }

    private fun startAttempt() {
        if (inBackground) return
        if (!com.superflix.app.tv.data.Net.online()) {
            watchdog?.cancel(); status = ""
            error = "Sin conexión a internet. Comprueba el wifi o el router y pulsa OK para reintentar."
            return
        }
        val (s, forceHls) = attempts.getOrNull(attempt) ?: run { fail(); return }
        status = if (attempt == 0) "Conectando…" else "Probando otra fuente (${attempt + 1}/${attempts.size})…"
        video.setMediaSource(sourceFor(s, forceHls))
        video.prepare()
        video.playWhenReady = true
        watchdog?.cancel()
        watchdog = App.scope.launch {
            delay(14_000)
            if (!video.isPlaying && channel != null && !inBackground) { attempt++; startAttempt() }
        }
    }

    private fun onVideoError(e: PlaybackException) {
        if (local != null) { error = "No se puede reproducir este archivo (${e.errorCodeName})"; return }
        if (channel == null) return
        // Se quedó atrás en un directo: volver al momento actual sin cambiar de fuente.
        if (e.errorCode == PlaybackException.ERROR_CODE_BEHIND_LIVE_WINDOW) { video.seekToDefaultPosition(); video.prepare(); return }
        // Ya sonaba bien: es un corte puntual, se reintenta la misma fuente una vez.
        if (playedOk && !retriedSame) { retriedSame = true; startAttempt(); return }
        attempt++; playedOk = false; retriedSame = false
        if (attempt < attempts.size) startAttempt() else fail()
    }

    private fun fail() {
        watchdog?.cancel()
        status = ""
        // Solo un aviso: el canal NO se oculta por un fallo puntual (lo decide la comprobación periódica).
        error = if (com.superflix.app.tv.data.Net.online()) "Este canal no emite ahora mismo. Pulsa OK para reintentar." else "Sin conexión a internet. Pulsa OK para reintentar."
    }

    private fun forcedType(url: String): String? {
        val u = url.lowercase().substringBefore('?')
        return when {
            u.endsWith(".m3u8") || u.contains(".m3u8") -> MimeTypes.APPLICATION_M3U8
            u.endsWith(".mpd") -> MimeTypes.APPLICATION_MPD
            u.endsWith(".ts") || u.endsWith(".mp4") || u.endsWith(".mkv") || u.endsWith(".mp3") || u.endsWith(".aac") || u.endsWith(".flv") -> "progressive"
            else -> null
        }
    }

    private fun sourceFor(s: StreamRef, forceHls: Boolean): MediaSource {
        val headers = HashMap<String, String>()
        s.referer?.let { headers["Referer"] = it; headers["Origin"] = it.trimEnd('/') }
        val ds = OkHttpDataSource.Factory(App.http).setUserAgent(s.userAgent ?: App.UA).setDefaultRequestProperties(headers)
        val b = MediaItem.Builder().setUri(s.url)
        when (forcedType(s.url)) {
            MimeTypes.APPLICATION_M3U8 -> b.setMimeType(MimeTypes.APPLICATION_M3U8)
            MimeTypes.APPLICATION_MPD -> b.setMimeType(MimeTypes.APPLICATION_MPD)
            null -> if (forceHls) b.setMimeType(MimeTypes.APPLICATION_M3U8)
        }
        b.setLiveConfiguration(MediaItem.LiveConfiguration.Builder().setTargetOffsetMs(8_000).build())
        return DefaultMediaSourceFactory(ds).createMediaSource(b.build())
    }

    // ---------- Archivos del disco ----------
    fun playLocal(list: List<MediaFile>, index: Int) {
        val f = list[index]
        channel = null; local = f; error = null; watchdog?.cancel()
        queue = list; queueIndex = index
        video.setMediaItem(MediaItem.fromUri(f.uri), App.prefs.resumeFor(f.key))
        video.prepare()
        video.playWhenReady = true
    }

    fun nextLocal(): Boolean {
        saveLocalPosition()
        if (queueIndex + 1 < queue.size) { playLocal(queue, queueIndex + 1); return true }
        return false
    }

    fun saveLocalPosition() {
        val f = local ?: return
        App.prefs.saveResume(f.key, f.title, video.currentPosition, video.duration.coerceAtLeast(0))
    }

    fun stopVideo() {
        saveLocalPosition()
        watchdog?.cancel()
        video.stop()
        video.clearMediaItems()
        channel = null; local = null; error = null; status = ""
    }

    // ---------- Radio y música ----------
    fun playRadio(c: Channel) {
        radio = c; radioTitle = null
        songs = emptyList()
        App.prefs.pushRadioRecent(c.id)
        val s = c.streams.first()
        val ds = OkHttpDataSource.Factory(App.http).setUserAgent(s.userAgent ?: App.UA)
        val b = MediaItem.Builder().setUri(s.url).setMediaMetadata(MediaMetadata.Builder().setStation(c.name).build())
        if (s.url.lowercase().contains(".m3u8")) b.setMimeType(MimeTypes.APPLICATION_M3U8)
        audio.setMediaSource(DefaultMediaSourceFactory(ds).createMediaSource(b.build()))
        audio.prepare()
        audio.playWhenReady = true
    }

    fun playSongs(list: List<MediaFile>, index: Int, shuffle: Boolean = false) {
        radio = null; radioTitle = null
        val l = if (shuffle) list.shuffled() else list
        songs = l; songIndex = if (shuffle) 0 else index
        audio.setMediaItems(l.map { f ->
            MediaItem.Builder().setUri(f.uri).setMediaId(f.key).setMediaMetadata(
                MediaMetadata.Builder().setTitle(f.title).setArtist(f.artist).setAlbumTitle(f.album).build()
            ).build()
        }, songIndex, 0)
        audio.prepare()
        audio.playWhenReady = true
    }

    val currentSong: MediaFile? get() = if (radio == null) songs.getOrNull(songIndex) else null

    private fun onAudioError() { radioTitle = "No se puede conectar con la emisora" }

    fun toggleAudio() { if (audio.isPlaying) audio.pause() else audio.play() }

    fun stopAudio() { audio.stop(); audio.clearMediaItems(); radio = null; radioTitle = null; songs = emptyList() }

    val audioActive: Boolean get() = radio != null || songs.isNotEmpty()
}
