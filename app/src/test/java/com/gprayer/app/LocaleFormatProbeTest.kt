package com.gprayer.app

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.gprayer.app.core.LocaleHelper
import com.gprayer.app.core.Prefs
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import java.time.ZonedDateTime
import java.time.format.DateTimeFormatter

/** تشخيص: ليه وقت الودجت بيطلع "?:??" أو ساعة غلط. */
@RunWith(RobolectricTestRunner::class)
class LocaleFormatProbeTest {

    @Test
    fun probe() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        Prefs.init(context)
        val locale = LocaleHelper.numberLocale(context)
        val t = ZonedDateTime.of(2026, 12, 24, 17, 1, 0, 0, java.time.ZoneId.of("Africa/Cairo"))
        println("LOCALE=" + locale + " tag=" + locale.toLanguageTag())
        for (pattern in listOf("h:mm", "H:mm", "hh:mm", "K:mm")) {
            val out = try {
                DateTimeFormatter.ofPattern(pattern, locale).format(t)
            } catch (e: Exception) {
                "EX " + e.javaClass.simpleName + ": " + e.message
            }
            println("PATTERN " + pattern + " -> " + out)
        }
        println("LANG=" + Prefs.language + " 24h=" + Prefs.use24Hour)
    }
}
