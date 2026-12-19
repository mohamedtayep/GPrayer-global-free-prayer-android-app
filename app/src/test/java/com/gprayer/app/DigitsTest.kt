package com.gprayer.app

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.gprayer.app.core.Digits
import com.gprayer.app.core.Formats
import com.gprayer.app.core.Prefs
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.time.Duration
import java.time.ZoneId
import java.time.ZonedDateTime

/**
 * SPEC: design handoff §7.5 — Arabic-Indic digits in every Arabic screen, Latin in English.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33])
class DigitsTest {

    private fun context(): Context = ApplicationProvider.getApplicationContext()

    @Test
    fun arabicScreensWriteArabicIndicDigits() {
        val context = context()
        Prefs.init(context)
        Prefs.language = "ar"
        Digits.init(context)
        assertTrue("a count in Arabic must use Arabic-Indic digits", Digits.of(604) == "٦٠٤")
        assertTrue("a countdown in Arabic must use Arabic-Indic digits", Formats.countdown(Duration.ofMinutes(9).plusSeconds(30)) == "٩:٣٠")
        val time = Formats.time(ZonedDateTime.now(ZoneId.of("Africa/Cairo")), context)
        assertTrue("a time in Arabic must use Arabic-Indic digits: $time", time.any { it in '٠'..'٩' })
    }

    @Test
    fun identifiersKeepTheirOwnDigits() {
        val context = context()
        Prefs.init(context)
        Prefs.language = "ar"
        Digits.init(context)
        val name = android.widget.TextView(context)
        name.text = "adhan_makkah.mp3"
        Digits.keepAsIs(name)
        Digits.applyTo(name)
        assertTrue(
            "a file name must read as it does on the device: ${name.text}",
            name.text.toString() == "adhan_makkah.mp3"
        )
        val count = android.widget.TextView(context)
        count.text = "604"
        Digits.applyTo(count)
        assertTrue("a plain number is still converted", count.text.toString() == "٦٠٤")
    }

    @Test
    fun englishScreensWriteLatinDigits() {
        val context = context()
        Prefs.init(context)
        Prefs.language = "en"
        Digits.init(context)
        assertTrue("English must stay Latin", Digits.of(604) == "604")
        assertTrue("an English countdown must stay Latin", Formats.countdown(Duration.ofMinutes(9).plusSeconds(30)) == "9:30")
        val time = Formats.time(ZonedDateTime.now(ZoneId.of("Africa/Cairo")), context)
        assertTrue("an English time must stay Latin: $time", time.none { it in '٠'..'٩' })
    }
}
