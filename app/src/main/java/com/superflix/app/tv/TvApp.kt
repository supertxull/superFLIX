package com.superflix.app.tv

import android.app.Application
import coil.ImageLoader
import coil.ImageLoaderFactory
import coil.decode.VideoFrameDecoder
import coil.disk.DiskCache
import coil.memory.MemoryCache
import com.superflix.app.tv.data.ChannelRepository
import com.superflix.app.tv.data.EpgRepository
import com.superflix.app.tv.data.HealthChecker
import com.superflix.app.tv.data.LibraryRepository
import com.superflix.app.tv.data.Prefs
import com.superflix.app.tv.data.RadioRepository
import com.superflix.app.tv.data.Updater
import com.superflix.app.tv.player.PlayerManager
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import okhttp3.OkHttpClient
import java.util.concurrent.TimeUnit

/** Punto único de acceso a los servicios de la app. */
object App {
    lateinit var app: android.app.Application
    /** Un error en una tarea de fondo se registra y se ignora: nunca cierra la app. */
    val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main + kotlinx.coroutines.CoroutineExceptionHandler { _, e ->
        android.util.Log.w("superTV", "Error en segundo plano", e)
    })
    const val UA = "Mozilla/5.0 (Linux; Android 13; H96 Max) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/120.0 Safari/537.36"

    val http: OkHttpClient by lazy {
        OkHttpClient.Builder()
            .connectTimeout(10, TimeUnit.SECONDS)
            .readTimeout(25, TimeUnit.SECONDS)
            .followRedirects(true)
            .followSslRedirects(true)
            .retryOnConnectionFailure(true)
            .addInterceptor { chain ->
                val req = chain.request()
                if (req.header("User-Agent") == null) chain.proceed(req.newBuilder().header("User-Agent", UA).build())
                else chain.proceed(req)
            }
            .build()
    }

    lateinit var prefs: Prefs
    lateinit var channels: ChannelRepository
    lateinit var epg: EpgRepository
    lateinit var radio: RadioRepository
    lateinit var library: LibraryRepository
    lateinit var health: HealthChecker
    lateinit var player: PlayerManager
    lateinit var updater: Updater
}

/** Arranque de la parte de TV (antes superTV): canales, radio, guía, biblioteca de música y fotos, reproductor. */
object TvInit {
    fun init(app: android.app.Application) {
        App.app = app
        App.prefs = Prefs(app)
        App.channels = ChannelRepository(app)
        App.epg = EpgRepository(app)
        App.radio = RadioRepository(app)
        App.library = LibraryRepository(app)
        App.health = HealthChecker(app)
        App.player = PlayerManager(app)
        App.updater = Updater(app)
    }

    fun imageLoader(ctx: android.content.Context): ImageLoader = ImageLoader.Builder(ctx)
        .okHttpClient { App.http }
        .components { add(VideoFrameDecoder.Factory()) }
        .memoryCache { MemoryCache.Builder(ctx).maxSizePercent(0.15).build() }
        .diskCache { DiskCache.Builder().directory(ctx.cacheDir.resolve("img")).maxSizeBytes(150L * 1024 * 1024).build() }
        .crossfade(180)
        .respectCacheHeaders(false)
        .build()
}
