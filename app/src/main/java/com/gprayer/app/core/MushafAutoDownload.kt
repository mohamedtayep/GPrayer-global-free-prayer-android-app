package com.gprayer.app.core

import android.content.Context
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities

/**
 * Starts the mushaf download by itself: when the app opens with a connection, and again
 * whenever the connection comes back, until the 604 pages are all on the device.
 */
object MushafAutoDownload {

    @Volatile private var watching = false

    fun maybeStart(context: Context) {
        if (MushafPages.isReady(context)) return
        if (MushafDownloadState.running) return
        if (!Net.online(context)) return
        try {
            com.gprayer.app.ui.MushafDownloadService.start(context)
        } catch (e: Exception) {
            MushafDownloadState.lastError = e.javaClass.simpleName + ": " + (e.message ?: "")
        }
    }

    /** Resumes the moment the phone gets a connection back. */
    fun watch(context: Context) {
        if (watching) return
        val manager = context.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager ?: return
        watching = true
        try {
            manager.registerDefaultNetworkCallback(object : ConnectivityManager.NetworkCallback() {
                override fun onAvailable(network: Network) {
                    maybeStart(context)
                }

                override fun onCapabilitiesChanged(network: Network, caps: NetworkCapabilities) {
                    if (caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)) maybeStart(context)
                }
            })
        } catch (e: Exception) {
            watching = false
        }
    }
}
