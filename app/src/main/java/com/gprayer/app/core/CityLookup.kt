package com.gprayer.app.core

import android.content.Context
import java.util.Locale

/**
 * Offline reverse geocoding: the nearest city from a bundled GeoNames list
 * (all Egyptian towns plus world cities over 100k). No network, no Play Services.
 */
object CityLookup {

    private class City(val lat: Double, val lon: Double, val ar: String, val en: String, val cc: String)

    private var cities: List<City>? = null

    private fun load(context: Context): List<City> {
        cities?.let { return it }
        val out = ArrayList<City>(6600)
        for (line in Assets.unxz(context, "cities.xz").lineSequence()) {
            if (line.startsWith("#")) continue
            val f = line.split('\t')
            if (f.size < 5) continue
            val lat = f[0].toDoubleOrNull() ?: continue
            val lon = f[1].toDoubleOrNull() ?: continue
            out.add(City(lat, lon, f[2], f[3], f.getOrNull(4)?.trim()?.uppercase(Locale.ROOT) ?: ""))
        }
        cities = out
        return out
    }

    /** One hit from the offline list: what to show, and where it is. */
    data class Hit(val name: String, val latin: String, val lat: Double, val lon: Double, val country: String = "")

    /** Free-text search over the same list: Arabic or English, offline. */
    fun search(context: Context, query: String, limit: Int = 25): List<Hit> {
        val q = query.trim().lowercase(Locale.ROOT)
        if (q.length < 2) return emptyList()
        val out = ArrayList<Hit>()
        for (c in load(context)) {
            if (c.ar.contains(q) || c.en.lowercase(Locale.ROOT).contains(q)) {
                out.add(Hit(c.ar.ifBlank { c.en }, c.en, c.lat, c.lon, c.cc))
                if (out.size >= limit) break
            }
        }
        return out
    }

    /** The country of the nearest city to a point, which is how the method follows the place. */
    fun countryAt(context: Context, lat: Double, lon: Double): String? {
        val list = load(context)
        if (list.isEmpty()) return null
        var best: City? = null
        var bestD = Double.MAX_VALUE
        for (c in list) {
            val dLat = Math.toRadians(c.lat - lat)
            val dLon = Math.toRadians(c.lon - lon)
            val mLat = Math.toRadians((c.lat + lat) / 2.0)
            val x = dLon * Math.cos(mLat)
            val d = dLat * dLat + x * x
            if (d < bestD) {
                bestD = d
                best = c
            }
        }
        return best?.cc?.takeIf { it.isNotBlank() }
    }

    fun nearest(context: Context, lat: Double, lon: Double): String? {
        val list = load(context)
        if (list.isEmpty()) return null
        var best: City? = null
        var bestD = Double.MAX_VALUE
        for (c in list) {
            val dLat = Math.toRadians(c.lat - lat)
            val dLon = Math.toRadians(c.lon - lon)
            val mLat = Math.toRadians((c.lat + lat) / 2.0)
            val x = dLon * Math.cos(mLat)
            val d = dLat * dLat + x * x
            if (d < bestD) {
                bestD = d
                best = c
            }
        }
        val city = best ?: return null
        // Further than ~90 km: better to keep the previous name than to name a far city.
        if (Math.sqrt(bestD) * 6371.0 > 90.0) return null
        val arabic = Locale.getDefault().language == "ar"
        return if (arabic) city.ar.ifBlank { city.en } else city.en
    }
}
