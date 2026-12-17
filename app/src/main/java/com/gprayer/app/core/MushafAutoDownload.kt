package com.gprayer.app.core

import android.content.Context
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities

/**
 * Starts the mushaf download by itself: once the main screen is up with a connection, and
 * again whenever the connection comes back, until the 604 pages are all on the device.
 * Nothing here is allowed to throw: the download is a background nicety, never a reason
 * for the app to fail.
 */
object MushafAutoDownload {

    @Volatile private var watching = false

    fun maybeStart(context: Context) {
        try {
            if (MushafPages.isReady(context)) return
            if (MushafDownloadState.running) return
            if (!Net.online(context)) return
            com.gprayer.app.ui.MushafDownloadService.start(context)
        } catch (e: Throwable) {
            MushafDownloadState.lastError = e.javaClass.simpleName + ": " + (e.message ?: "")
        }
    }

    /** Resumes the moment the phone gets a connection back. */
    fun watch(context: Context) {
        if (watching) return
        watching = true
        try {
            val manager = context.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager
                ?: return
            manager.registerDefaultNetworkCallback(object : ConnectivityManager.NetworkCallback() {
                override fun onAvailable(network: Network) {
                    maybeStart(context)
                }

                override fun onCapabilitiesChanged(network: Network, caps: NetworkCapabilities) {
                    if (caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)) maybeStart(context)
                }
            })
        } catch (e: Throwable) {
            watching = false
        }
    }
}
