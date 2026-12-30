package com.gprayer.app

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.gprayer.app.core.AyahShare
import com.gprayer.app.core.Digits
import com.gprayer.app.core.Prefs
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * SPEC: ayah menu — copy/share text, one ayah or a range inside one surah, with the
 * surah name and the ayah number(s) in the app's own digits.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33])
class AyahShareTest {

    private fun context(): Context = ApplicationProvider.getApplicationContext()

    @Test
    fun oneAyahCarriesItsTextNameAndNumber() {
        val context = context()
        Prefs.init(context)
        Prefs.language = "ar"
        Digits.init(context)
        val text = AyahShare.text(context, AyahShare.Span(2, 255))
        assertTrue("the verse text is missing: $text", text.contains("﴿"))
        assertTrue("the surah name is missing: $text", text.contains("البقرة"))
        assertTrue("the ayah number is missing: $text", text.contains("٢٥٥"))
    }

    @Test
    fun aRangeListsEveryAyahAndOneFooter() {
        val context = context()
        Prefs.init(context)
        Prefs.language = "ar"
        Digits.init(context)
        val text = AyahShare.text(context, AyahShare.Span(2, 255, 257))
        val verses = text.lines().count { it.startsWith("﴿") }
        assertTrue("expected three verses, got $verses", verses == 3)
        assertTrue("the range footer is missing: $text", text.contains("٢٥٥–٢٥٧"))
        assertTrue("only one footer line is allowed", text.lines().count { it.startsWith("— ") } == 1)
    }

    @Test
    fun englishUsesLatinDigits() {
        val context = context()
        Prefs.init(context)
        Prefs.language = "en"
        Digits.init(context)
        val text = AyahShare.text(context, AyahShare.Span(1, 1, 2))
        assertTrue("English must stay Latin: $text", text.contains("1") && !text.any { it in '٠'..'٩' })
    }

    @Test
    fun anInvalidSpanProducesNothing() {
        val context = context()
        Prefs.init(context)
        assertTrue(AyahShare.text(context, AyahShare.Span(0, 1)).isEmpty())
        assertTrue(AyahShare.text(context, AyahShare.Span(2, 0)).isEmpty())
    }
}
