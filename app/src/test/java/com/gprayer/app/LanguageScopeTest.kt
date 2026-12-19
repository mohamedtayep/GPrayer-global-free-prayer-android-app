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
 * The app ships eight interfaces. A stored setting that names none of them must land on Arabic,
 * and a surah name follows the script of the interface, never the Arabic file.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33], qualifiers = "ar-rEG-w411dp-h891dp-xxhdpi")
class LanguageScopeTest {

    private fun context() = ApplicationProvider.getApplicationContext<android.content.Context>()

    @Test
    fun everyShippedLanguageIsOffered() {
        assertEquals(listOf("ar", "en", "fr", "es", "tr", "ru", "in", "ur"), LocaleHelper.SUPPORTED)
    }

    @Test
    fun aStoredLanguageOutsideTheScopeFallsBackToArabic() {
        Prefs.init(context())
        for (leftover in listOf("de", "it", "pt", "zz", "", "id-ID")) {
            Prefs.language = leftover
            assertEquals("stored '$leftover' must fall back to Arabic", "ar", LocaleHelper.tag())
        }
        Prefs.language = "en"
        assertEquals("en", LocaleHelper.tag())
    }

    @Test
    fun surahNamesFollowTheScriptOfTheInterface() {
        Prefs.init(context())
        for (tag in listOf("en", "fr", "es", "tr", "ru", "in")) {
            Prefs.language = tag
            assertEquals("$tag must read the Latin name", "Al-Baqara", QuranMeta.name(2))
            assertEquals("$tag must read the Latin name", "An-Naas", QuranMeta.name(114))
        }
        // Urdu is written in the Arabic script, so it reads the Arabic name too.
        for (tag in listOf("ar", "ur")) {
            Prefs.language = tag
            assertEquals("$tag must read the Arabic name", "البقرة", QuranMeta.name(2))
            assertEquals("$tag must read the Arabic name", "الناس", QuranMeta.name(114))
        }
    }

    @Test
    fun surahNamesFollowTheInterfaceLanguage() {
        Prefs.init(context())
        Prefs.language = "en"
        assertEquals("Al-Baqara", QuranMeta.name(2, latin = true))
        assertEquals("An-Naas", QuranMeta.name(114, latin = true))
        Prefs.language = "ar"
        assertEquals("البقرة", QuranMeta.name(2, latin = false))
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
