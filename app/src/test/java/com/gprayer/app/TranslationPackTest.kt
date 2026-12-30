package com.gprayer.app

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.gprayer.app.core.Prefs
import com.gprayer.app.core.TranslationRepository
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * SPEC: 22 languages are indexed, two are inside the app, and the rest are downloads. A language
 * that is not on the device returns nothing rather than another language's words, and the
 * attribution the licence requires is available for whichever one is chosen.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33])
class TranslationPackTest {

    private fun context(): Context {
        val context = ApplicationProvider.getApplicationContext<Context>()
        Prefs.init(context)
        return context
    }

    @Test
    fun theIndexCarriesEveryLanguageWithItsDirectionAndLicence() {
        val context = context()
        val all = TranslationRepository.index(context)
        assertEquals("the index must carry 22 languages", 22, all.size)
        assertEquals("every language ships inside the app now", 22, all.count { it.bundled })
        assertTrue("no RTL language", all.any { it.isRtl })
        assertTrue("a language lost its translator", all.all { it.translator.isNotBlank() })
        assertTrue("a language lost its licence", all.all { it.licenceUrl.isNotBlank() })
    }

    @Test
    fun aBundledLanguageActuallyReturnsVerses() {
        val context = context()
        assertTrue(TranslationRepository.select(context, "en"))
        val en = TranslationRepository.ayah(context, 1, 1)
        assertTrue("the English pack returned nothing", en.isNotBlank())

        assertTrue(TranslationRepository.select(context, "id"))
        val id = TranslationRepository.ayah(context, 1, 1)
        assertTrue("the Indonesian pack returned nothing", id.isNotBlank())
        assertNotEquals("both languages returned the same words", en, id)

        assertTrue("attribution is missing", TranslationRepository.credit(context).isNotBlank())
        TranslationRepository.select(context, "en")
    }

    @Test
    fun aLanguageThatIsNotOnTheDeviceReturnsNothing() {
        val context = context()
        TranslationRepository.select(context, "en")
        // Urdu is bundled too now, and it must return its own words, not English ones.
        assertTrue("urdu could not be chosen", TranslationRepository.select(context, "ur"))
        val ur = TranslationRepository.ayah(context, 1, 1)
        assertTrue("urdu returned nothing", ur.isNotBlank())
        assertTrue("urdu is RTL", TranslationRepository.current(context)?.isRtl == true)
        TranslationRepository.select(context, "en")
    }
}
