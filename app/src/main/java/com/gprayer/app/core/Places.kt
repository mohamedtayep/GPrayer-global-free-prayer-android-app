package com.gprayer.app.core

import android.content.Context

/** A place the user saved (home, work, parents' house) for one-tap switching. */
data class SavedPlace(val name: String, val lat: Double, val lon: Double)

object Places {

    private const val KEY = "saved_places"
    private const val SEP = "\n"

    fun all(context: Context): List<SavedPlace> {
        Prefs.init(context)
        val raw = Prefs.cache().getString(KEY, "").orEmpty()
        if (raw.isBlank()) return emptyList()
        return raw.split(SEP).mapNotNull { line ->
            val f = line.split('|')
            if (f.size < 3) null
            else {
                val lat = f[1].toDoubleOrNull() ?: return@mapNotNull null
                val lon = f[2].toDoubleOrNull() ?: return@mapNotNull null
                SavedPlace(f[0], lat, lon)
            }
        }
    }

    private fun store(context: Context, list: List<SavedPlace>) {
        Prefs.init(context)
        val raw = list.joinToString(SEP) { "${it.name.replace('|', ' ')}|${it.lat}|${it.lon}" }
        Prefs.cache().edit().putString(KEY, raw).apply()
    }

    fun save(context: Context, place: SavedPlace) {
        val list = all(context).filterNot { it.name.equals(place.name, ignoreCase = true) }
        store(context, (list + place).take(8))
    }

    fun remove(context: Context, name: String) {
        store(context, all(context).filterNot { it.name == name })
    }

    /** Makes a saved place the active one and refreshes everything that depends on it. */
    fun apply(context: Context, place: SavedPlace) {
        Prefs.lat = place.lat
        Prefs.lon = place.lon
        Prefs.city = place.name
        Prefs.cityManual = true
        Prefs.hasLocation = true
        CalcMethod.applyForPlace(context, place.lat, place.lon)
        Prefs.rememberPlaceZone()
        TimesRepository.resetCache()
        // عيب ١٧: المكان اليدوي ماكانش بيثبّت البلد، فالمنطقة الزمنية والودجت يطلعوا غلط.
        runCatching {
            CityLookup.nearestHit(context, place.lat, place.lon)?.let {
                Prefs.country = it.country
                Prefs.storeCountry(it.country)
            }
        }
        // «الودجت يتحدّث لوحده من غير ما يتشال ويتركب» — تحديث فوري لكل النسخ
        runCatching { com.gprayer.app.widget.Widgets.placeChanged(context) }
    }
}
