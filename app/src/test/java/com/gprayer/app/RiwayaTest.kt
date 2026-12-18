package com.gprayer.app

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.gprayer.app.core.Prefs
import com.gprayer.app.core.QuranDisplay
import com.gprayer.app.core.QuranMeta
import com.gprayer.app.ui.QuranIndexActivity
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

/**
 * SPEC: shubah ships beside hafs — the same 6236 verses in the same order, so nothing in the
 * reader, the marks or the pages has to move. What must change is the text itself.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33], qualifiers = "ar-rEG-w411dp-h891dp-xxhdpi")
class RiwayaTest {

    private fun context(): Context {
        val context = ApplicationProvider.getApplicationContext<Context>()
        Prefs.init(context)
        return context
    }

    @Test
    fun shubahIsCompleteAndInTheSameOrder() {
        val context = context()
        Prefs.quranRiwaya = "shubah"
        var ayat = 0
        for (surah in 1..QuranMeta.SURAH_COUNT) {
            val verses = QuranDisplay.surah(context, surah)
            assertEquals("surah $surah has the wrong verse count", QuranMeta.ayahCounts[surah - 1], verses.size)
            assertTrue("surah $surah has an empty verse", verses.none { it.isBlank() })
            ayat += verses.size
        }
        assertEquals("shubah must carry the whole mushaf", 6236, ayat)
        Prefs.quranRiwaya = "hafs"
    }

    @Test
    fun theTwoRiwayatDifferWhereTheyShould() {
        val context = context()
        Prefs.quranRiwaya = "hafs"
        val hafs = QuranDisplay.ayah(context, 2, 255)
        Prefs.quranRiwaya = "shubah"
        val shubah = QuranDisplay.ayah(context, 2, 255)

        assertTrue("hafs text is empty", hafs.isNotBlank())
        assertTrue("shubah text is empty", shubah.isNotBlank())
        // Both open with the same words; the difference is in the consonants and the marks.
        assertNotEquals("shubah is showing the hafs text", hafs, shubah)
        assertTrue("shubah does not start with Allah", shubah.startsWith("ٱللَّهُ") || shubah.startsWith("ٱللَّهُ"))
        Prefs.quranRiwaya = "hafs"
    }

    @Test
    fun theSwitchIsOnTheIndexAndSticks() {
        val context = context()
        Prefs.quranRiwaya = "hafs"
        val activity = Robolectric.buildActivity(QuranIndexActivity::class.java).setup().get()
        shadowOf(android.os.Looper.getMainLooper()).idle()

        val chips = ArrayList<android.widget.TextView>()
        fun walk(view: android.view.View) {
            if (view is android.widget.TextView && view.text in listOf("حفص", "شعبة")) chips.add(view)
            if (view is android.view.ViewGroup) for (i in 0 until view.childCount) walk(view.getChildAt(i))
        }
        walk(activity.window.decorView)
        assertEquals("the index has no riwaya switch", 2, chips.size)

        chips.first { it.text == "شعبة" }.performClick()
        shadowOf(android.os.Looper.getMainLooper()).idle()
        assertEquals("choosing shubah did not stick", "shubah", Prefs.quranRiwaya)
        Prefs.quranRiwaya = "hafs"
    }
}
