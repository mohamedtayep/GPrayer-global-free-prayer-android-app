package com.gprayer.app.core

import android.content.Context
import android.net.ConnectivityManager
import android.net.NetworkCapabilities

/**
 * Whether the phone has a working connection right now. Every call is guarded: a missing
 * permission or a vendor quirk reports "no connection" instead of taking the app down.
 */
object Net {

    fun online(context: Context): Boolean = capabilities(context)
        ?.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET) == true

    fun unmetered(context: Context): Boolean = capabilities(context)
        ?.hasCapability(NetworkCapabilities.NET_CAPABILITY_NOT_METERED) == true

    private fun capabilities(context: Context): NetworkCapabilities? = try {
        val manager = context.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager
        val network = manager?.activeNetwork
        if (manager == null || network == null) null else manager.getNetworkCapabilities(network)
    } catch (e: Throwable) {
        null
    }
}
