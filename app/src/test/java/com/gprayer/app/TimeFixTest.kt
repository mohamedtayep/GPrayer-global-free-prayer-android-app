package com.gprayer.app

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.gprayer.app.core.Prefs
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.time.ZoneId
import java.time.ZonedDateTime

/** المواقيت بتوقيت المدينة، وص/م من الساعة نفسها. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33], qualifiers = "ar-rEG-w360dp-h720dp-hdpi")
class TimeFixTest {

    @Test
    fun theZoneFollowsTheCity() {
        println("PROBE EG=" + com.gprayer.app.core.TimeZones.forCountry("EG", 31.7) +
            " SA=" + com.gprayer.app.core.TimeZones.forCountry("SA", 46.7) +
            " US=" + com.gprayer.app.core.TimeZones.forCountry("US", -74.0) +
            " XX=" + com.gprayer.app.core.TimeZones.forCountry("XX", 31.0))
        assertEquals("Africa/Cairo", com.gprayer.app.core.TimeZones.forCountry("EG", 31.7))
        assertEquals("Asia/Riyadh", com.gprayer.app.core.TimeZones.forCountry("SA", 46.7))
        assertEquals("Etc/GMT-2", com.gprayer.app.core.TimeZones.forCountry("XX", 31.0))
        // وجرجا بتوقيت القاهرة مهما كان توقيت الجهاز
        Prefs.init(ApplicationProvider.getApplicationContext())
        Prefs.timeZoneOverride = com.gprayer.app.core.TimeZones.forCountry("EG", 31.7)
        assertEquals(ZoneId.of("Africa/Cairo"), Prefs.zone())
    }

    @Test
    fun theMorningAndEveningMarkersAreRight() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        Prefs.init(context); Prefs.language = "ar"; Prefs.use24Hour = false
        val zone = ZoneId.of("Africa/Cairo")
        val fajr = ZonedDateTime.of(2026, 12, 24, 5, 7, 0, 0, zone)
        val maghrib = ZonedDateTime.of(2026, 12, 24, 19, 6, 0, 0, zone)
        val f = com.gprayer.app.core.Formats.timeParts(context, fajr)
        val m = com.gprayer.app.core.Formats.timeParts(context, maghrib)
        println("PROBE fajr=" + f.first + " " + f.second + " maghrib=" + m.first + " " + m.second)
        assertEquals("ص", f.second)
        assertEquals("م", m.second)
    }
}
