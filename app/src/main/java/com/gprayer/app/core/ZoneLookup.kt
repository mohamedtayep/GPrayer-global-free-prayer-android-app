package com.gprayer.app.core

import java.time.Instant
import java.time.ZoneId

/**
 * The time zone of the place the times are for, worked out on the phone.
 *
 * SPEC: with location denied the app falls back to a city, and that city is not necessarily in
 * the phone's own zone — a phone set to UTC showing Cairo's times was two hours out. The zone
 * comes from the place, and only when the place is unknown does the phone's own zone apply.
 *
 * The zone list is the phone's own: every zone id carries its region, so the country narrows it
 * and, where a country spans several zones, the longitude picks the one nearest the sun.
 */
object ZoneLookup {

    private var byCountry: Map<String, List<String>>? = null

    @Synchronized
    private fun table(): Map<String, List<String>> {
        byCountry?.let { return it }
        val out = HashMap<String, MutableList<String>>()
        try {
            for (id in android.icu.util.TimeZone.getAvailableIDs()) {
                // The phone's own ICU data is the source: no table ships with the app.
                val region = try {
                    android.icu.util.TimeZone.getRegion(id)
                } catch (e: Exception) {
                    null
                } ?: continue
                if (region.length != 2 || region == "001") continue
                out.getOrPut(region.uppercase()) { ArrayList() }.add(id)
            }
        } catch (e: Throwable) {
            // No ICU on this build: the phone's own zone is still a sane answer.
        }
        byCountry = out
        return out
    }

    /** The zone for a place, or null when the country is not known. */
    fun forPlace(countryCode: String, longitude: Double): ZoneId? {
        val cc = countryCode.trim().uppercase()
        if (cc.length != 2) return null
        val ids = table()[cc] ?: return null
        val id = when {
            ids.isEmpty() -> return null
            ids.size == 1 -> ids[0]
            // Several zones in one country: the one whose offset is closest to the place's own
            // solar offset, which is what a reader there would call their zone.
            else -> {
                val solar = (longitude / 15.0)
                ids.minByOrNull { zone ->
                    val offset = try {
                        ZoneId.of(zone).rules.getOffset(Instant.now()).totalSeconds / 3600.0
                    } catch (e: Exception) {
                        99.0
                    }
                    kotlin.math.abs(offset - solar)
                } ?: return null
            }
        }
        return try {
            ZoneId.of(id)
        } catch (e: Exception) {
            null
        }
    }
}
