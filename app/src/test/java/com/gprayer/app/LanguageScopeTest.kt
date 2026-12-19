package com.gprayer.app

import androidx.test.core.app.ApplicationProvider
import com.gprayer.app.core.LocaleHelper
import com.gprayer.app.core.Prefs
import com.gprayer.app.core.QuranMeta
import com.gprayer.app.core.QuranMetaLatin
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * b40 ships Arabic and English only. A phone or a stored setting left over from the eight-language
 * build must land on Arabic, not on an interface whose strings are half translated.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33], qualifiers = "ar-rEG-w411dp-h891dp-xxhdpi")
class LanguageScopeTest {

    private fun context() = ApplicationProvider.getApplicationContext<android.content.Context>()

    @Test
    fun onlyArabicAndEnglishAreOffered() {
        assertEquals(listOf("ar", "en"), LocaleHelper.SUPPORTED)
    }

    @Test
    fun aStoredLanguageOutsideTheScopeFallsBackToArabic() {
        Prefs.init(context())
        for (leftover in listOf("fr", "tr", "id", "ur", "es", "ru", "zz", "")) {
            Prefs.language = leftover
            assertEquals("stored '$leftover' must fall back to Arabic", "ar", LocaleHelper.tag())
        }
        Prefs.language = "en"
        assertEquals("en", LocaleHelper.tag())
    }

    @Test
    fun surahNamesFollowTheInterfaceLanguage() {
        Prefs.init(context())
        Prefs.language = "en"
        assertEquals("Al-Baqara", QuranMeta.name(2, english = true))
        assertEquals("An-Naas", QuranMeta.name(114, english = true))
        Prefs.language = "ar"
        assertEquals("البقرة", QuranMeta.name(2, english = false))
    }

    @Test
    fun everySurahHasALatinNameWithoutArabicLetters() {
        assertEquals(QuranMeta.SURAH_COUNT, QuranMetaLatin.names.size)
        assertEquals(QuranMeta.SURAH_COUNT, QuranMetaLatin.meanings.size)
        val arabic = Regex("[\\u0600-\\u06FF]")
        for (name in QuranMetaLatin.names) {
            assertTrue("empty latin name", name.isNotBlank())
            assertFalse("latin name carries Arabic letters: $name", arabic.containsMatchIn(name))
        }
    }
}
