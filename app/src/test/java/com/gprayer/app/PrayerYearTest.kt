package com.gprayer.app

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.batoulapps.adhan.Coordinates
import com.batoulapps.adhan.HighLatitudeRule
import com.batoulapps.adhan.Madhab
import com.batoulapps.adhan.PrayerTimes
import com.batoulapps.adhan.data.DateComponents
import com.gprayer.app.core.CountryMethods
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.TimeZone

/**
 * SPEC: the 365-day harness — every reference city, every day, every prayer, written to a CSV
 * that the published calendars are compared against once they arrive. This test proves the
 * computation runs and is sane; the comparison is a separate step.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33], qualifiers = "ar-rEG-w411dp-h891dp-xxhdpi")
class PrayerYearTest {

    private data class City(
        val name: String,
        val country: String,
        val lat: Double,
        val lon: Double,
        val zone: String,
        val highLat: HighLatitudeRule = HighLatitudeRule.MIDDLE_OF_THE_NIGHT
    )

    private val cities = listOf(
        City("makkah", "SA", 21.4225, 39.8262, "Asia/Riyadh"),
        City("madinah", "SA", 24.4672, 39.6111, "Asia/Riyadh"),
        City("riyadh", "SA", 24.7136, 46.6753, "Asia/Riyadh"),
        City("cairo", "EG", 30.0444, 31.2357, "Africa/Cairo"),
        City("alexandria", "EG", 31.2001, 29.9187, "Africa/Cairo"),
        City("aswan", "EG", 24.0889, 32.8998, "Africa/Cairo"),
        City("istanbul", "TR", 41.0082, 28.9784, "Europe/Istanbul"),
        City("karachi", "PK", 24.8607, 67.0011, "Asia/Karachi"),
        City("jakarta", "ID", -6.2088, 106.8456, "Asia/Jakarta"),
        City("doha", "QA", 25.2854, 51.5310, "Asia/Qatar"),
        City("kuwait", "KW", 29.3759, 47.9774, "Asia/Kuwait"),
        City("london", "GB", 51.5072, -0.1276, "Europe/London"),
        City("moscow", "RU", 55.7558, 37.6173, "Europe/Moscow", HighLatitudeRule.SEVENTH_OF_THE_NIGHT),
        City("tromso", "NO", 69.6492, 18.9553, "Europe/Oslo", HighLatitudeRule.SEVENTH_OF_THE_NIGHT)
    )

    private fun parameters(context: Context, city: City): com.batoulapps.adhan.CalculationParameters {
        val fromCountry = CountryMethods.parameters(context, city.country)
        assertNotNull("no country parameters for ${city.country}", fromCountry)
        val params = fromCountry!!
        params.madhab = Madhab.SHAFI
        params.highLatitudeRule = city.highLat
        return params
    }

    @Test
    fun theWholeYearComputesForEveryReferenceCity() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val outDir = File("/tmp/prayer-times-365").apply { mkdirs() }
        val start = LocalDate.of(2027, 1, 1)
        val formatter = DateTimeFormatter.ofPattern("HH:mm")
        var totalRows = 0
        for (city in cities) {
            val params = parameters(context, city)
            val zone = ZoneId.of(city.zone)
            val old = TimeZone.getDefault()
            val file = File(outDir, "${city.name}.csv")
            file.printWriter().use { out ->
                out.println("date,prayer,app_time,rule")
                try {
                    TimeZone.setDefault(TimeZone.getTimeZone(zone))
                    val coordinates = Coordinates(city.lat, city.lon)
                    for (day in 0 until 365) {
                        val date = start.plusDays(day.toLong())
                        val components = DateComponents(date.year, date.monthValue, date.dayOfMonth)
                        val times = PrayerTimes(coordinates, components, params)
                        val rows = listOf(
                            "fajr" to times.fajr,
                            "sunrise" to times.sunrise,
                            "dhuhr" to times.dhuhr,
                            "asr" to times.asr,
                            "maghrib" to times.maghrib,
                            "isha" to times.isha
                        )
                        for ((name, at) in rows) {
                            // A polar day has no such time at all: the CSV says so instead of
                            // inventing a value, which is what the app must also do on screen.
                            val local = at?.toInstant()?.atZone(zone)
                            out.println("$date,$name,${local?.format(formatter) ?: "unavailable"},${city.highLat}")
                            totalRows++
                        }
                    }
                } finally {
                    TimeZone.setDefault(old)
                }
            }
            assertTrue("${city.name} produced no rows", file.length() > 1000)
        }
        // 14 cities × 365 days × 6 times
        assertEquals(14 * 365 * 6, totalRows)
        println("PRAYER-YEAR rows=$totalRows cities=${cities.size}")
    }

    @Test
    fun theCountryTableCoversTheReferenceCountries() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        assertEquals(244, CountryMethods.count(context))
        for (city in cities) {
            assertNotNull("missing ${city.country}", CountryMethods.parameters(context, city.country))
        }
    }
}
