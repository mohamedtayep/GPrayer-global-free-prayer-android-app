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
import java.util.Locale

/**
 * كل لغة في `SUPPORTED` لازم يكون ليها موارد فعلًا. لغة مخزّنة من بيلد أقدم ومش في القايمة
 * لازم ترجع عربي، مش واجهة نصها مترجم ونصها عربي.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33], qualifiers = "ar-rEG-w411dp-h891dp-xxhdpi")
class LanguageScopeTest {

    private fun context() = ApplicationProvider.getApplicationContext<android.content.Context>()

    @Test
    fun everyOfferedLanguageIsAShippedOne() {
        // قرار محمد (٣٠ ديسمبر): الست لغات (am · bs · sq · ta · th · tl) مسجّلة كـPLANNED
        // لحد ما ترجمتها تنزل — مش بتتعرض في القوائم قبل كده.
        assertEquals(LocaleHelper.SHIPPED, LocaleHelper.OFFERED.map { it.first })
        assertTrue("ar لازم يفضل معروض", "ar" in LocaleHelper.OFFERED.map { it.first })
        assertTrue("en لازم يفضل معروض", "en" in LocaleHelper.OFFERED.map { it.first })
        assertTrue(
            "كل لغة معروضة لازم تكون في SUPPORTED",
            LocaleHelper.OFFERED.all { it.first in LocaleHelper.SUPPORTED }
        )
        assertEquals(
            "اللغات المنتظرة لازم تكون في SUPPORTED كمان",
            LocaleHelper.PLANNED.map { it.first },
            LocaleHelper.PLANNED.filter { it.first in LocaleHelper.SUPPORTED }.map { it.first }
        )
        assertTrue("مفيش لغة في PLANNED وSHIPPED في نفس الوقت",
            LocaleHelper.PLANNED.none { it.first in LocaleHelper.SHIPPED })
    }

    /** اتجاه الكتابة والأرقام: الستة الجداد LTR، والعربي وحده أرقام عربية-هندية. */
    @Test
    fun directionAndNumeralsFollowTheLanguage() {
        val context = context()
        Prefs.init(context)
        val rtl = setOf("ar", "fa", "ur")
        for (tag in LocaleHelper.SUPPORTED) {
            Prefs.language = tag
            assertEquals("اتجاه $tag", tag in rtl, LocaleHelper.isRtl(context))
            val formatted = String.format(LocaleHelper.numberLocale(context), "%d", 1234)
            if (tag == "ar") {
                assertEquals("أرقام عربية-هندية في ar", "١٢٣٤", formatted)
            } else {
                assertEquals("أرقام لاتينية في $tag", "1234", formatted)
            }
        }
        Prefs.language = "ar"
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
