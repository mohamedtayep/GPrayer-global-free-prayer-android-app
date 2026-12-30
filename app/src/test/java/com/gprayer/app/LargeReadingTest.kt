package com.gprayer.app

import android.content.Context
import android.os.Looper
import android.view.View
import android.view.ViewGroup
import android.widget.TextView
import androidx.test.core.app.ApplicationProvider
import com.gprayer.app.core.Prefs
import com.gprayer.app.ui.QuranReaderActivity
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

/**
 * SPEC: "large" is a reading mode, not a zoomed page. The verses of the surah follow one another
 * in a big type in an ordinary scroll, and a tap on a verse opens that verse's actions.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33], qualifiers = "ar-rEG-w411dp-h891dp-xxhdpi")
class LargeReadingTest {

    private fun reader(large: Boolean): QuranReaderActivity {
        val context = ApplicationProvider.getApplicationContext<Context>()
        Prefs.init(context)
        Prefs.quranLargeReading = large
        Prefs.quranContinuous = false
        Prefs.quranTextScale = 1f
        val intent = android.content.Intent(context, QuranReaderActivity::class.java)
            .putExtra(QuranReaderActivity.EXTRA_SURAH, 1)
            .putExtra(QuranReaderActivity.EXTRA_AYAH, 1)
            .putExtra(QuranReaderActivity.EXTRA_PAGE, 1)
        val activity = Robolectric.buildActivity(QuranReaderActivity::class.java, intent).setup().get()
        shadowOf(Looper.getMainLooper()).idle()
        val root = activity.window.decorView
        root.measure(
            View.MeasureSpec.makeMeasureSpec(1080, View.MeasureSpec.EXACTLY),
            View.MeasureSpec.makeMeasureSpec(1900, View.MeasureSpec.EXACTLY)
        )
        root.layout(0, 0, 1080, 1900)
        shadowOf(Looper.getMainLooper()).idle()
        return activity
    }

    private fun texts(view: View): List<TextView> {
        val out = ArrayList<TextView>()
        if (view is TextView) out.add(view)
        if (view is ViewGroup) for (i in 0 until view.childCount) out.addAll(texts(view.getChildAt(i)))
        return out
    }

    @Test
    fun largeShowsTheVersesInOneBigScrollAndATapOpensTheVerse() {
        val activity = reader(large = true)
        val root = activity.window.decorView
        assertTrue("the page pager is not the reading surface here", activity.findViewById<View>(R.id.pagePager).visibility == View.GONE)
        assertTrue("the continuous sheet is not either", activity.findViewById<View>(R.id.pageList).visibility == View.GONE)

        val verses = texts(root).filter { it.textSize > 60f && it.text.isNotBlank() }
        println("large reading verses: ${verses.size} size ${verses.firstOrNull()?.textSize}")
        assertTrue("the surah's verses are set large: ${verses.size}", verses.size >= 7)
        assertTrue("the type is the large one", verses.first().textSize >= 60f)

        val readerRoot = activity.findViewById<ViewGroup>(R.id.readerRoot)
        val before = readerRoot.childCount
        verses[2].performClick()
        shadowOf(Looper.getMainLooper()).idle()
        assertTrue("a tap on a verse opens its actions", readerRoot.childCount > before)
    }

    @Test
    fun thePageIsStillThePageWhenLargeIsOff() {
        val activity = reader(large = false)
        assertTrue(
            "the mushaf page is the reading surface",
            activity.findViewById<View>(R.id.pagePager).visibility == View.VISIBLE
        )
    }
}
