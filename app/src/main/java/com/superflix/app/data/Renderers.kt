package com.superflix.app.data

import android.content.Context
import androidx.annotation.OptIn
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.DefaultRenderersFactory
import androidx.media3.exoplayer.audio.AudioCapabilities
import androidx.media3.exoplayer.audio.AudioSink
import androidx.media3.exoplayer.audio.DefaultAudioSink

/**
 * Cómo se crean los "descodificadores" del reproductor (películas y TV):
 * - Primero FFmpeg para el audio (AC3, E-AC3, DTS, TrueHD…), como hace VLC.
 * - Sin "passthrough": el sonido siempre sale como audio normal (PCM). Muchas TV Box dicen que
 *   pueden mandar Dolby/DTS a la tele y luego fallan (ERROR_CODE_AUDIO_TRACK_INIT_FAILED).
 */
@OptIn(UnstableApi::class)
object Renderers {
    fun create(ctx: Context): DefaultRenderersFactory = object : DefaultRenderersFactory(ctx) {
        override fun buildAudioSink(context: Context, enableFloatOutput: Boolean, enableAudioTrackPlaybackParams: Boolean): AudioSink =
            DefaultAudioSink.Builder(context)
                .setAudioCapabilities(AudioCapabilities.DEFAULT_AUDIO_CAPABILITIES)
                .setEnableFloatOutput(false)
                .setEnableAudioTrackPlaybackParams(enableAudioTrackPlaybackParams)
                .build()
    }.setExtensionRendererMode(DefaultRenderersFactory.EXTENSION_RENDERER_MODE_PREFER).setEnableDecoderFallback(true)
}
