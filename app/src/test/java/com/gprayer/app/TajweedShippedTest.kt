package com.gprayer.app

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.gprayer.app.core.Prefs
import com.gprayer.app.core.QuranDisplay
import com.gprayer.app.core.TajweedPack
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * SPEC: the annotations must ship with the app and land on this app's own text.
 * The test opens the shipped asset and checks every span of a sample of ayat against the
 * code points of the verse the reader actually draws.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33])
class TajweedShippedTest {

    @Test
    fun thePackShipsAndOpens() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        Prefs.init(context)
        val pack = TajweedPack.forContext(context)
        assertNotNull("the shipped tajweed pack did not open", pack)
        assertEquals(6235, pack!!.ayahCount)
        assertEquals(178625, pack.spanCount)
    }

    @Test
    fun everySpanOfASampleSitsInsideItsVerse() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        Prefs.init(context)
        val pack = TajweedPack.forContext(context)!!
        val sample = listOf(1 to 1, 1 to 7, 2 to 1, 2 to 255, 18 to 1, 36 to 1, 55 to 1, 112 to 1)
        var spans = 0
        for ((surah, ayah) in sample) {
            val text = QuranDisplay.stripBasmala(context, surah, ayah, QuranDisplay.surah(context, surah)[ayah - 1])
            val length = text.codePointCount(0, text.length)
            for (span in pack.spans(surah, ayah)) {
                spans++
                assertTrue("$surah:$ayah span ${span.start}..${span.end} outside 0..$length", span.start >= 0 && span.end <= length)
                assertTrue("$surah:$ayah empty span", span.end > span.start)
            }
        }
        assertTrue("no spans found in the sample", spans > 0)
    }

    @Test
    fun aVerseWithoutRulesIsNotAnError() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        Prefs.init(context)
        val pack = TajweedPack.forContext(context)!!
        // 20:1 is declared as having no annotations at the source; it must simply be empty.
        assertTrue(pack.spans(20, 1).isEmpty())
    }
}
