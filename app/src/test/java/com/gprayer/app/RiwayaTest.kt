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
 * SPEC: one riwaya ships — Hafs, the Uthmani text. The app carries the whole mushaf, and no
 * screen offers a riwaya the app cannot show.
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
    fun hafsIsCompleteAndInOrder() {
        val context = context()
        var ayat = 0
        for (surah in 1..QuranMeta.SURAH_COUNT) {
            val verses = QuranDisplay.surah(context, surah)
            assertEquals("surah $surah has the wrong verse count", QuranMeta.ayahCounts[surah - 1], verses.size)
            assertTrue("surah $surah has an empty verse", verses.none { it.isBlank() })
            ayat += verses.size
        }
        assertEquals("the mushaf must be complete", 6236, ayat)
    }

    @Test
    fun theIndexOffersNoRiwayaItCannotShow() {
        Prefs.quranRiwaya = "hafs"
        val activity = Robolectric.buildActivity(QuranIndexActivity::class.java).setup().get()
        shadowOf(android.os.Looper.getMainLooper()).idle()

        val texts = ArrayList<String>()
        fun walk(view: android.view.View) {
            if (view is android.widget.TextView) view.text?.toString()?.let { texts.add(it) }
            if (view is android.view.ViewGroup) for (i in 0 until view.childCount) walk(view.getChildAt(i))
        }
        walk(activity.window.decorView)
        assertTrue("the index still shows a riwaya chip", texts.none { it == "حفص" || it == "شعبة" })
        assertEquals("a riwaya other than hafs was stored", "hafs", Prefs.quranRiwaya)
    }
}
