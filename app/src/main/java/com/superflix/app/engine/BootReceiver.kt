package com.superflix.app.engine

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent

/** Al encender la TV Box, la app arranca (App.onCreate) y reanuda las descargas pendientes. */
class BootReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        // App.onCreate ya ha puesto en marcha el motor; en cuanto cargue, pedirá el servicio.
        // Se arranca el servicio ya (Android solo lo permite justo al encender); si no queda
        // nada pendiente, se apaga solo al cabo de unos segundos.
        try {
            androidx.core.content.ContextCompat.startForegroundService(context, Intent(context, TorrentService::class.java))
        } catch (_: Exception) { }
    }
}
