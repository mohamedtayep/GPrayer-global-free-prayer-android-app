package com.gprayer.app

import android.content.Context
import android.os.Looper
import android.view.View
import android.view.ViewGroup
import androidx.test.core.app.ApplicationProvider
import com.gprayer.app.core.MushafLayout
import com.gprayer.app.core.Prefs
import com.gprayer.app.ui.QuranReaderActivity
import com.gprayer.app.ui.views.WrittenPageView
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

/**
 * The reader must set the page from the printed layout, not from the flowing fallback.
 *
 * This is the difference between a mushaf page and a screen of text: the band, the fifteen lines
 * and the page's own breaks only exist on the printed path. A change made to that path is
 * invisible until this passes, which is exactly how two rounds of page fixes reached the screen
 * unchanged.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33], qualifiers = "ar-rEG-w411dp-h891dp-xxhdpi")
class PrintedPagePathTest {

    private fun pageViews(view: View, out: MutableList<WrittenPageView> = ArrayList()): List<WrittenPageView> {
        if (view is WrittenPageView) out.add(view)
        if (view is ViewGroup) for (i in 0 until view.childCount) pageViews(view.getChildAt(i), out)
        return out
    }

    @Test
    fun theReaderSetsThePageFromThePrintedLayout() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        Prefs.init(context)
        // The layout loads off the main thread; this waits for it the way the page does.
        val reason = MushafLayout.probe(context)
        assertTrue(
            "the printed layout could not be read, so every page falls back to the flowing " +
                "text: $reason",
            reason.isEmpty()
        )
        assertNotNull(
            "the printed layout never loaded, so every page falls back to the flowing text",
            MushafLayout.await(context)
        )

        val intent = android.content.Intent(context, QuranReaderActivity::class.java)
            .putExtra(QuranReaderActivity.EXTRA_PAGE, 562)
        val controller = Robolectric.buildActivity(QuranReaderActivity::class.java, intent).setup()
        shadowOf(Looper.getMainLooper()).idle()
        val activity = controller.get()
        val root: View = activity.window.decorView
        root.measure(
            View.MeasureSpec.makeMeasureSpec(1233, View.MeasureSpec.EXACTLY),
            View.MeasureSpec.makeMeasureSpec(2598, View.MeasureSpec.EXACTLY)
        )
        root.layout(0, 0, 1233, 2598)
        shadowOf(Looper.getMainLooper()).idle()

        val pages = pageViews(root)
        assertTrue("no page view on the reader", pages.isNotEmpty())
        val page = pages.firstOrNull { it.page == 562 } ?: pages.first()
        assertTrue(
            "page ${page.page} fell back to the flowing text instead of the printed layout",
            page.printedPath
        )
    }
}
