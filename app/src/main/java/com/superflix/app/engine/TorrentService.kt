package com.superflix.app.engine

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.net.wifi.WifiManager
import android.os.Build
import android.os.IBinder
import android.os.PowerManager
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat
import com.superflix.app.App
import com.superflix.app.MainActivity
import com.superflix.app.R
import com.superflix.app.data.Fmt

/**
 * Servicio en primer plano: mantiene vivas las descargas aunque salgas de superFLIX
 * (y evita que la wifi o el procesador se duerman mientras descarga).
 */
class TorrentService : Service() {
    private var wake: PowerManager.WakeLock? = null
    private var wifi: WifiManager.WifiLock? = null

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        running = true
        val n = build(this)
        try {
            if (Build.VERSION.SDK_INT >= 29) startForeground(ID, n, ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC)
            else startForeground(ID, n)
        } catch (_: Exception) { }
        try {
            wake = (getSystemService(POWER_SERVICE) as PowerManager).newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "superflix:descargas").apply { setReferenceCounted(false); acquire() }
            @Suppress("DEPRECATION")
            wifi = (applicationContext.getSystemService(WIFI_SERVICE) as WifiManager).createWifiLock(WifiManager.WIFI_MODE_FULL_HIGH_PERF, "superflix:wifi").apply { setReferenceCounted(false); acquire() }
        } catch (_: Exception) { }
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (!App.engine.hasActive() && App.engine.started) stopSelf()
        return START_STICKY
    }

    override fun onDestroy() {
        running = false
        try { App.engine.saveAll() } catch (_: Exception) { }
        try { wake?.release() } catch (_: Exception) { }
        try { wifi?.release() } catch (_: Exception) { }
        super.onDestroy()
    }

    companion object {
        const val ID = 41
        const val CH_RUN = "descargas"
        const val CH_DONE = "terminadas"
        @Volatile var running = false

        fun channels(ctx: Context) {
            val nm = ctx.getSystemService(NotificationManager::class.java) ?: return
            nm.createNotificationChannel(NotificationChannel(CH_RUN, "Descargas en curso", NotificationManager.IMPORTANCE_LOW))
            nm.createNotificationChannel(NotificationChannel(CH_DONE, "Descargas terminadas", NotificationManager.IMPORTANCE_HIGH))
        }

        private fun openApp(ctx: Context) = PendingIntent.getActivity(
            ctx, 0, Intent(ctx, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )

        private fun build(ctx: Context): Notification {
            val e = App.engine
            val n = e.items.count { !it.done && !it.paused }
            val text = if (e.vpnBlocked) "En pausa: no hay VPN" else "↓ ${Fmt.speed(e.totalDown)}  ↑ ${Fmt.speed(e.totalUp)}"
            return NotificationCompat.Builder(ctx, CH_RUN)
                .setSmallIcon(R.mipmap.ic_launcher)
                .setContentTitle(if (n == 1) "Descargando 1 archivo" else "Descargando $n descargas")
                .setContentText(text)
                .setOngoing(true).setOnlyAlertOnce(true).setSilent(true)
                .setContentIntent(openApp(ctx))
                .build()
        }

        /** Arranca el servicio si hay algo descargando. */
        fun ensure(ctx: Context) {
            if (running || !App.engine.hasActive()) return
            try { ContextCompat.startForegroundService(ctx, Intent(ctx, TorrentService::class.java)) } catch (_: Exception) { }
        }

        /** Actualiza la notificación y se apaga solo cuando ya no queda nada activo. */
        fun refresh(ctx: Context) {
            if (!running) { ensure(ctx); return }
            if (!App.engine.hasActive()) {
                try { ctx.stopService(Intent(ctx, TorrentService::class.java)) } catch (_: Exception) { }
                return
            }
            try { ctx.getSystemService(NotificationManager::class.java)?.notify(ID, build(ctx)) } catch (_: Exception) { }
        }

        fun notifyDone(ctx: Context, name: String, playIntent: PendingIntent) {
            val n = NotificationCompat.Builder(ctx, CH_DONE)
                .setSmallIcon(R.mipmap.ic_launcher)
                .setContentTitle("Descarga terminada")
                .setContentText(name)
                .setAutoCancel(true)
                .setPriority(NotificationCompat.PRIORITY_HIGH)
                .setContentIntent(playIntent)
                .build()
            try { ctx.getSystemService(NotificationManager::class.java)?.notify(name.hashCode(), n) } catch (_: Exception) { }
        }
    }
}
