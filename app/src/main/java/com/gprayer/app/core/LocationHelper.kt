package com.gprayer.app.core

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.location.Location
import android.location.LocationListener
import android.location.LocationManager
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import androidx.core.content.ContextCompat

/** One-shot GPS lookup with a last-known fallback. No Play Services needed. */
object LocationHelper {

    fun hasPermission(context: Context): Boolean {
        val fine = ContextCompat.checkSelfPermission(context, Manifest.permission.ACCESS_FINE_LOCATION)
        val coarse = ContextCompat.checkSelfPermission(context, Manifest.permission.ACCESS_COARSE_LOCATION)
        return fine == PackageManager.PERMISSION_GRANTED || coarse == PackageManager.PERMISSION_GRANTED
    }

    fun lastKnown(context: Context): Location? {
        if (!hasPermission(context)) return null
        val manager = context.getSystemService(Context.LOCATION_SERVICE) as? LocationManager ?: return null
        return try {
            val providers = listOf(LocationManager.GPS_PROVIDER, LocationManager.NETWORK_PROVIDER, LocationManager.PASSIVE_PROVIDER)
            var best: Location? = null
            for (provider in providers) {
                if (!manager.isProviderEnabled(provider)) continue
                val location = manager.getLastKnownLocation(provider) ?: continue
                if (best == null || location.time > best!!.time) best = location
            }
            best
        } catch (e: SecurityException) {
            null
        } catch (e: Exception) {
            null
        }
    }

    /**
     * Asks for a single fix; calls back on the main thread with null on failure or timeout.
     */
    fun requestOnce(context: Context, timeoutMs: Long = 20000, callback: (Location?) -> Unit): () -> Unit {
        if (!hasPermission(context)) {
            callback(null)
            return {}
        }
        val manager = context.getSystemService(Context.LOCATION_SERVICE) as? LocationManager
        if (manager == null) {
            callback(lastKnown(context))
            return {}
        }
        val handler = Handler(Looper.getMainLooper())
        var finished = false

        fun finish(location: Location?) {
            if (finished) return
            finished = true
            handler.removeCallbacksAndMessages(null)
            callback(location ?: lastKnown(context))
        }

        val listener = object : LocationListener {
            override fun onLocationChanged(location: Location) = finish(location)
            override fun onStatusChanged(provider: String?, status: Int, extras: Bundle?) {}
            override fun onProviderEnabled(provider: String) {}
            override fun onProviderDisabled(provider: String) {}
        }

        handler.postDelayed({ finish(null) }, timeoutMs)
        // SPEC: the caller holds the activity, so it must be able to stop the wait in onDestroy.
        try {
            val provider = when {
                manager.isProviderEnabled(LocationManager.GPS_PROVIDER) -> LocationManager.GPS_PROVIDER
                manager.isProviderEnabled(LocationManager.NETWORK_PROVIDER) -> LocationManager.NETWORK_PROVIDER
                else -> null
            }
            if (provider == null) {
                finish(null)
                return {}
            }
            manager.requestSingleUpdate(provider, listener, Looper.getMainLooper())
        } catch (e: SecurityException) {
            finish(null)
        } catch (e: Exception) {
            finish(null)
        }
        return {
            try { manager.removeUpdates(listener) } catch (e: Exception) { /* already gone */ }
            finish(null)
        }
    }
}
