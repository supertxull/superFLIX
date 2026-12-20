package com.superflix.app.data

import android.content.Context
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue

class Prefs(ctx: Context) {
    private val sp = ctx.getSharedPreferences("superflix", Context.MODE_PRIVATE)

    var saveDir by mutableStateOf(sp.getString("saveDir", "") ?: "")
        private set
    fun chooseSaveDir(v: String) { saveDir = v; sp.edit().putString("saveDir", v).apply() }

    /** Carpeta de música y fotos (vacía = los discos USB). */
    var musicDir by mutableStateOf(sp.getString("musicDir", "") ?: "")
        private set
    fun chooseMusicDir(v: String) { musicDir = v; sp.edit().putString("musicDir", v).apply() }

    /** Por defecto: descargar en la memoria interna y al terminar pasarlo al disco. */
    var stagedDefault by mutableStateOf(sp.getBoolean("staged", true))
        private set
    fun setStaged(v: Boolean) { stagedDefault = v; sp.edit().putBoolean("staged", v).apply() }

    /** Límite de subida en KB/s (por defecto 100). */
    var upKBps by mutableIntStateOf(sp.getInt("upKBps", 100))
        private set
    fun setUp(v: Int) { upKBps = v; sp.edit().putInt("upKBps", v).apply() }

    /** Límite de bajada en KB/s (0 = sin límite). */
    var downKBps by mutableIntStateOf(sp.getInt("downKBps", 0))
        private set
    fun setDown(v: Int) { downKBps = v; sp.edit().putInt("downKBps", v).apply() }

    /** Reproductor: false = ExoPlayer y, si falla, VLC · true = siempre VLC. */
    var vlcAlways by mutableStateOf(sp.getBoolean("vlcAlways", false))
        private set
    fun setVlcAlways(v: Boolean) { vlcAlways = v; sp.edit().putBoolean("vlcAlways", v).apply() }

    var vpnOnly by mutableStateOf(sp.getBoolean("vpnOnly", false))
        private set
    fun setVpn(v: Boolean) { vpnOnly = v; sp.edit().putBoolean("vpnOnly", v).apply() }

    var lastUpdateCheck: Long
        get() = sp.getLong("lastUpdateCheck", 0)
        set(v) { sp.edit().putLong("lastUpdateCheck", v).apply() }

    /** Posición donde te quedaste viendo cada archivo ("Seguir viendo") y cuándo lo viste. */
    fun position(path: String): Long = sp.getLong("pos:$path", 0)
    fun watchedAt(path: String): Long = sp.getLong("at:$path", 0)
    fun setPosition(path: String, ms: Long) {
        sp.edit().putLong("pos:$path", ms).putLong("at:$path", if (ms > 0) System.currentTimeMillis() else 0).apply()
        watchTick++
    }
    fun setDuration(path: String, ms: Long) { if (ms > 0) sp.edit().putLong("dur:$path", ms).apply() }
    /** Parte vista (0..1) para la barrita de "Seguir viendo". */
    fun progress(path: String): Float {
        val d = sp.getLong("dur:$path", 0); val p = position(path)
        return if (d > 0) (p.toFloat() / d).coerceIn(0f, 1f) else if (p > 0) 0.1f else 0f
    }
    /** Cambia cada vez que se guarda una posición (para refrescar "Seguir viendo"). */
    var watchTick by mutableIntStateOf(0)
        private set

    /** Clave de TMDB (se guarda solo en esta TV Box). */
    var tmdbKey by mutableStateOf(sp.getString("tmdbKey", "") ?: "")
        private set
    fun changeTmdbKey(v: String) { tmdbKey = v.trim(); sp.edit().putString("tmdbKey", v.trim()).apply() }
}
