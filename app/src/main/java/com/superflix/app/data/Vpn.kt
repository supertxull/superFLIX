package com.superflix.app.data

import android.content.Context
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import java.net.NetworkInterface

object Vpn {
    /** ¿Hay una VPN activa en la TV Box? */
    @Suppress("DEPRECATION")
    fun active(ctx: Context): Boolean {
        try {
            val cm = ctx.getSystemService(ConnectivityManager::class.java)
            if (cm != null && cm.allNetworks.any { cm.getNetworkCapabilities(it)?.hasTransport(NetworkCapabilities.TRANSPORT_VPN) == true }) return true
        } catch (_: Exception) { }
        return try {
            NetworkInterface.getNetworkInterfaces()?.toList().orEmpty().any { ni ->
                ni.isUp && Regex("^(tun|wg|ppp|ipsec|utun)\\d*").containsMatchIn(ni.name)
            }
        } catch (_: Exception) { false }
    }
}
