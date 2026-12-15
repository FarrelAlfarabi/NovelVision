package com.novelvision.app.data

import android.content.Context
import android.net.ConnectivityManager
import android.net.NetworkCapabilities

class NetworkStatus(context: Context) {
    private val cm = context.getSystemService(ConnectivityManager::class.java)

    /** True on Wi-Fi or any network the system does not bill per megabyte. */
    fun isUnmetered(): Boolean {
        val caps = cm?.getNetworkCapabilities(cm.activeNetwork) ?: return false
        return caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_NOT_METERED)
    }
}
