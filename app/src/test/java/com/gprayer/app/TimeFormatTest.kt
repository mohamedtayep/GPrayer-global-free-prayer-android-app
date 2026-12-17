package com.gprayer.app

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.gprayer.app.core.Formats
import com.gprayer.app.core.Prefs
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.time.ZoneId
import java.time.ZonedDateTime

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33], qualifiers = "ar-rEG-w360dp-h800dp-xxhdpi")
class TimeFormatTest {

    @Test
    fun fajrMarker() {
        val c = ApplicationProvider.getApplicationContext<Context>()
        Prefs.init(c)
        val zone = ZoneId.of("Africa/Cairo")
        val fajr = ZonedDateTime.of(2026, 12, 17, 5, 4, 0, 0, zone)
        val asr = ZonedDateTime.of(2026, 12, 17, 17, 4, 0, 0, zone)
        println("LIST fajr = " + Formats.time(fajr, c))
        println("CARD fajr = " + Formats.timeParts(c, fajr))
        println("LIST asr  = " + Formats.time(asr, c))
        println("CARD asr  = " + Formats.timeParts(c, asr))
    }
}
