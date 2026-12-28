package com.gprayer.app

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.gprayer.app.core.CalcMethod
import com.gprayer.app.core.Digits
import com.gprayer.app.core.Formats
import com.gprayer.app.core.Prayer
import com.gprayer.app.core.Prefs
import com.gprayer.app.core.TimesRepository
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import java.time.LocalDate

/** وقت الودجت لازم يكون وقت المدينة نفسه، والساعة ١٢ لازم تفرّق ص/م صح. */
@RunWith(RobolectricTestRunner::class)
class WidgetTimeTest {

    private fun cairo() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        Prefs.init(context)
        Prefs.city = "القاهرة"
        Prefs.lat = 30.0444
        Prefs.lon = 31.2357
        Prefs.method = CalcMethod.EGYPTIAN
        Prefs.use24Hour = false
        TimesRepository.resetCache()
    }

    @Test
    fun maghribIsAfternoonInCairo() {
        cairo()
        val context = ApplicationProvider.getApplicationContext<Context>()
        val day = TimesRepository.day(LocalDate.of(2026, 12, 24))
        val maghrib = day.at(Prayer.MAGHRIB)
        // القاهرة في ديسمبر: المغرب بين ١٦:٥٥ و١٧:١٠
        assertEquals(17, maghrib.hour)
        val text = Formats.time(maghrib, context)
        println("MAGHRIB=" + maghrib + " TEXT=" + text)
        assertEquals("٥:٠١ م", text)
    }

    @Test
    fun noonAndMidnightMarkers() {
        cairo()
        val context = ApplicationProvider.getApplicationContext<Context>()
        val day = TimesRepository.day(LocalDate.of(2026, 12, 24))
        val dhuhr = day.at(Prayer.DHUHR)
        val fajr = day.at(Prayer.FAJR)
        println("DHUHR=" + Formats.time(dhuhr, context) + " FAJR=" + Formats.time(fajr, context))
        // الظهر في القاهرة ديسمبر ≈ ١١:٥٥، فلازم يقول ١١ ص مش ١٢
        assertEquals(11, dhuhr.hour)
        assertEquals("١١:", Formats.time(dhuhr, context).substring(0, 3))
        assertEquals("١٢:", Formats.time(dhuhr.plusHours(1), context).substring(0, 3))
    }
}
