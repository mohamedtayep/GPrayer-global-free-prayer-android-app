package com.gprayer.app.core

import android.content.Context
import com.batoulapps.adhan.CalculationMethod
import com.batoulapps.adhan.CalculationParameters
import com.batoulapps.adhan.PrayerAdjustments

/**
 * SPEC: the country decides the calculation, with the angles and the minute adjustments its
 * own authority publishes. Table: country → method → angles → adjustments → source basis.
 *
 * The angles come from the same adhan library the app computes with, so a country whose
 * published method has no preset here (Diyanet, Kemenag) is expressed as raw angles instead
 * of being approximated by the nearest preset.
 */
object CountryMethods {

    data class Row(
        val country: String,
        val method: String,
        val fajrAngle: Double,
        val ishaAngle: Double,
        val ishaInterval: Int,
        val adjustments: Map<String, Int>,
        val basis: String
    )

    private var table: Map<String, Row>? = null

    private fun load(context: Context): Map<String, Row> {
        table?.let { return it }
        val out = HashMap<String, Row>(260)
        try {
            val text = Assets.text(context, "country_method.tsv")
            for (line in text.lineSequence()) {
                if (line.isBlank() || line.startsWith("country\t")) continue
                val f = line.split('\t')
                if (f.size < 7) continue
                val adjustments = HashMap<String, Int>(6)
                for (part in f[6].split('·')) {
                    val bits = part.trim().split(' ')
                    if (bits.size == 2) {
                        val value = bits[1].removePrefix("+").toIntOrNull() ?: continue
                        adjustments[bits[0].lowercase()] = value
                    }
                }
                out[f[0].uppercase()] = Row(
                    country = f[0].uppercase(),
                    method = f[1],
                    fajrAngle = f[3].toDoubleOrNull() ?: 18.0,
                    ishaAngle = f[4].toDoubleOrNull() ?: 17.0,
                    ishaInterval = f[5].toIntOrNull() ?: 0,
                    adjustments = adjustments,
                    basis = f.getOrNull(7) ?: "default"
                )
            }
        } catch (e: Exception) {
            // An unreadable table leaves the app on the user's own method.
        }
        table = out
        return out
    }

    fun row(context: Context, country: String?): Row? =
        country?.let { load(context)[it.uppercase()] }

    /** The parameters for a country, or null when the table has nothing to say about it. */
    fun parameters(context: Context, country: String?): CalculationParameters? {
        val row = row(context, country) ?: return null
        val preset = when (row.method) {
            "egyptian" -> CalculationMethod.EGYPTIAN
            "umm_al_qura" -> CalculationMethod.UMM_AL_QURA
            "mwl" -> CalculationMethod.MUSLIM_WORLD_LEAGUE
            "karachi" -> CalculationMethod.KARACHI
            "isna" -> CalculationMethod.NORTH_AMERICA
            "dubai" -> CalculationMethod.DUBAI
            "kuwait" -> CalculationMethod.KUWAIT
            "qatar" -> CalculationMethod.QATAR
            "singapore" -> CalculationMethod.SINGAPORE
            else -> CalculationMethod.OTHER
        }
        val params = if (row.ishaInterval > 0) {
            CalculationParameters(row.fajrAngle, row.ishaInterval, preset)
        } else {
            CalculationParameters(row.fajrAngle, row.ishaAngle, preset)
        }
        if (row.adjustments.isNotEmpty()) {
            val a = PrayerAdjustments()
            a.fajr = row.adjustments["fajr"] ?: 0
            a.sunrise = row.adjustments["sunrise"] ?: 0
            a.dhuhr = row.adjustments["dhuhr"] ?: 0
            a.asr = row.adjustments["asr"] ?: 0
            a.maghrib = row.adjustments["maghrib"] ?: 0
            a.isha = row.adjustments["isha"] ?: 0
            params.withMethodAdjustments(a)
        }
        return params
    }

    fun count(context: Context): Int = load(context).size
}
