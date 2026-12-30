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
import androidx.core.location.LocationManagerCompat

/**
 * One-shot GPS lookup with an honest answer.
 *
 * SPEC: a granted permission is not a working GPS. The helper checks the device's location switch
 * before it asks for a fix and tells the caller which of the four things happened, so the screen can
 * say "the location is off" instead of carrying on with a city that was never measured. A failed
 * lookup returns null and never a remembered city: the user is told the place is unknown.
 */
object LocationHelper {

    private const val TAG = "GpLocation"

    enum class FixState { OK, PERMISSION_DENIED, LOCATION_OFF, TIMEOUT }

    fun hasPermission(context: Context): Boolean {
        val fine = ContextCompat.checkSelfPermission(context, Manifest.permission.ACCESS_FINE_LOCATION)
        val coarse = ContextCompat.checkSelfPermission(context, Manifest.permission.ACCESS_COARSE_LOCATION)
        return fine == PackageManager.PERMISSION_GRANTED || coarse == PackageManager.PERMISSION_GRANTED
    }

    /** The device's own location switch: GPS or network location actually turned on. */
    fun locationEnabled(context: Context): Boolean {
        val manager = context.getSystemService(Context.LOCATION_SERVICE) as? LocationManager ?: return false
        return try {
            LocationManagerCompat.isLocationEnabled(manager)
        } catch (e: Exception) {
            false
        }
    }

    /** A remembered fix, for times and qibla; never shown to the user as "your city". */
    // الكشف عن الإذن في أول سطر (hasPermission) — lint مايتبعش الدالة المساعدة.
    @android.annotation.SuppressLint("MissingPermission")
    fun lastKnown(context: Context): Location? {
        if (!hasPermission(context) || !locationEnabled(context)) return null
        val manager = context.getSystemService(Context.LOCATION_SERVICE) as? LocationManager ?: return null
        return try {
            val providers = listOf(
                LocationManager.GPS_PROVIDER,
                LocationManager.NETWORK_PROVIDER,
                LocationManager.PASSIVE_PROVIDER
            )
            var best: Location? = null
            for (provider in providers) {
                if (!manager.isProviderEnabled(provider)) continue
                val location = manager.getLastKnownLocation(provider) ?: continue
                if (best == null || location.time > best!!.time) best = location
            }
            best
        } catch (e: Exception) {
            null
        }
    }

    /**
     * Asks for a single fix and reports exactly what happened. A timeout reports TIMEOUT with a null
     * location - it does not fall back to an old one, because an old fix is not this user's place.
     */
    @android.annotation.SuppressLint("MissingPermission")
    fun requestOnce(context: Context, timeoutMs: Long = 12000, callback: (Location?, FixState) -> Unit) {
        if (!hasPermission(context)) {
            callback(null, FixState.PERMISSION_DENIED)
            return
        }
        if (!locationEnabled(context)) {
            callback(null, FixState.LOCATION_OFF)
            return
        }
        val manager = context.getSystemService(Context.LOCATION_SERVICE) as? LocationManager
        if (manager == null) {
            callback(null, FixState.TIMEOUT)
            return
        }
        val handler = Handler(Looper.getMainLooper())
        var finished = false
        var registered: LocationListener? = null

        fun finish(location: Location?) {
            if (finished) return
            finished = true
            handler.removeCallbacksAndMessages(null)
            registered?.let { runCatching { manager.removeUpdates(it) } }
            android.util.Log.d(TAG, "requestOnce: finished location=${location != null}")
            callback(location, if (location != null) FixState.OK else FixState.TIMEOUT)
        }

        val listener = object : LocationListener {
            override fun onLocationChanged(location: Location) = finish(location)
            override fun onStatusChanged(provider: String?, status: Int, extras: Bundle?) {}
            override fun onProviderEnabled(provider: String) {}
            override fun onProviderDisabled(provider: String) {}
        }

        registered = listener
        handler.postDelayed({ finish(null) }, timeoutMs)
        try {
            // SPEC: the two providers answer in different places - GPS outdoors, the network
            // provider indoors. Asking only one of them left the button dead on a phone whose
            // GPS switch is on but which never gets a fix inside a building. Both are asked at
            // once and the first fix wins.
            val providers = ArrayList<String>(2)
            if (manager.isProviderEnabled(LocationManager.GPS_PROVIDER)) providers.add(LocationManager.GPS_PROVIDER)
            if (manager.isProviderEnabled(LocationManager.NETWORK_PROVIDER)) providers.add(LocationManager.NETWORK_PROVIDER)
            android.util.Log.d(TAG, "requestOnce: providers=$providers")
            if (providers.isEmpty()) {
                finish(null)
                return
            }
            for (provider in providers) {
                manager.requestSingleUpdate(provider, listener, Looper.getMainLooper())
            }
        } catch (e: Exception) {
            android.util.Log.w(TAG, "requestOnce failed: $e")
            finish(null)
        }
    }

    /**
     * Watches the provider switches while the screen is up, so turning the GPS on retries by itself.
     * Returns the function that stops watching.
     */
    @android.annotation.SuppressLint("MissingPermission")
    fun watchEnabled(context: Context, onEnabled: () -> Unit): () -> Unit {
        // نفس حماية lastKnown/requestOnce: من غير الإذن مفيش مراقبة لمزوّد الموقع.
        if (!hasPermission(context)) return {}
        val manager = context.getSystemService(Context.LOCATION_SERVICE) as? LocationManager
            ?: return {}
        val listener = object : LocationListener {
            override fun onProviderEnabled(provider: String) {
                if (locationEnabled(context)) onEnabled()
            }
            override fun onProviderDisabled(provider: String) {}
            override fun onLocationChanged(location: Location) {}
            override fun onStatusChanged(provider: String?, status: Int, extras: Bundle?) {}
        }
        if (!hasPermission(context)) return {}
        return try {
            for (provider in listOf(LocationManager.GPS_PROVIDER, LocationManager.NETWORK_PROVIDER)) {
                manager.requestLocationUpdates(provider, 0L, 0f, listener, Looper.getMainLooper())
            }
            { try { manager.removeUpdates(listener) } catch (e: Exception) { } }
        } catch (e: Exception) {
            { }
        }
    }
}
