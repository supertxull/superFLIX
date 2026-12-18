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

    /** Límite de subida en KB/s (por defecto 100). */
    var upKBps by mutableIntStateOf(sp.getInt("upKBps", 100))
        private set
    fun setUp(v: Int) { upKBps = v; sp.edit().putInt("upKBps", v).apply() }

    /** Límite de bajada en KB/s (0 = sin límite). */
    var downKBps by mutableIntStateOf(sp.getInt("downKBps", 0))
        private set
    fun setDown(v: Int) { downKBps = v; sp.edit().putInt("downKBps", v).apply() }

    var vpnOnly by mutableStateOf(sp.getBoolean("vpnOnly", false))
        private set
    fun setVpn(v: Boolean) { vpnOnly = v; sp.edit().putBoolean("vpnOnly", v).apply() }

    var lastUpdateCheck: Long
        get() = sp.getLong("lastUpdateCheck", 0)
        set(v) { sp.edit().putLong("lastUpdateCheck", v).apply() }

    /** Posición donde te quedaste viendo cada archivo ("Seguir viendo"). */
    fun position(path: String): Long = sp.getLong("pos:$path", 0)
    fun setPosition(path: String, ms: Long) { sp.edit().putLong("pos:$path", ms).apply() }
}
