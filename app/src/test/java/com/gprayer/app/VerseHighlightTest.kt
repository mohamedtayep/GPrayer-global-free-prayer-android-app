package com.gprayer.app

import android.content.Context
import android.content.Intent
import android.graphics.Color
import android.text.Spannable
import android.text.style.BackgroundColorSpan
import android.view.View
import android.view.ViewGroup
import android.widget.TextView
import androidx.test.core.app.ApplicationProvider
import com.gprayer.app.core.Prefs
import com.gprayer.app.core.QuranPages
import com.gprayer.app.ui.QuranReaderActivity
import com.gprayer.app.ui.views.WrittenPageView
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

/** SPEC: the tapped verse is tinted while its sheet is open, and the tint goes when it closes. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33], qualifiers = "ar-rEG-w411dp-h891dp-xxhdpi")
class VerseHighlightTest {

    private fun views(view: View): List<View> {
        val out = ArrayList<View>()
        out.add(view)
        if (view is ViewGroup) for (i in 0 until view.childCount) out.addAll(views(view.getChildAt(i)))
        return out
    }

    @Test
    fun tappingAVerseTintsItAndClosingLiftsTheTint() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        Prefs.init(context)
        Prefs.quranContinuous = false
        Prefs.tajweed = true
        val intent = Intent(context, QuranReaderActivity::class.java)
            .putExtra(QuranReaderActivity.EXTRA_SURAH, 2)
            .putExtra(QuranReaderActivity.EXTRA_AYAH, 1)
            .putExtra(QuranReaderActivity.EXTRA_PAGE, QuranPages.pageOf(context, 2, 1))
        val activity = Robolectric.buildActivity(QuranReaderActivity::class.java, intent).setup().get()
        shadowOf(android.os.Looper.getMainLooper()).idle()
        val root = activity.window.decorView
        root.measure(
            View.MeasureSpec.makeMeasureSpec(1080, View.MeasureSpec.EXACTLY),
            View.MeasureSpec.makeMeasureSpec(1900, View.MeasureSpec.EXACTLY)
        )
        root.layout(0, 0, 1080, 1900)
        shadowOf(android.os.Looper.getMainLooper()).idle()

        val page = views(activity.window.decorView).filterIsInstance<WrittenPageView>().first()
        val (surah, ayah) = page.firstVerseOnPage() ?: throw AssertionError("the page holds no verse")
        page.highlightVerse(surah, ayah, Color.argb(0x33, 0xB0, 0x8A, 0x3E))
        val text = page.pageText() as? Spannable
            ?: throw AssertionError("the page text is not spannable")
        val tints = text.getSpans(0, text.length, BackgroundColorSpan::class.java)
        assertTrue("the verse was not tinted", tints.isNotEmpty())
        assertTrue("the tint covers nothing", text.getSpanEnd(tints.first()) > text.getSpanStart(tints.first()))

        page.clearHighlight()
        assertEquals("the tint stayed after closing", 0, text.getSpans(0, text.length, BackgroundColorSpan::class.java).size)
    }

    @Test
    fun theReaderTintsTheVerseItOpens() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        Prefs.init(context)
        val intent = Intent(context, QuranReaderActivity::class.java)
            .putExtra(QuranReaderActivity.EXTRA_SURAH, 2)
            .putExtra(QuranReaderActivity.EXTRA_AYAH, 1)
            .putExtra(QuranReaderActivity.EXTRA_PAGE, QuranPages.pageOf(context, 2, 1))
        val activity = Robolectric.buildActivity(QuranReaderActivity::class.java, intent).setup().get()
        shadowOf(android.os.Looper.getMainLooper()).idle()
        val root = activity.window.decorView
        root.measure(
            View.MeasureSpec.makeMeasureSpec(1080, View.MeasureSpec.EXACTLY),
            View.MeasureSpec.makeMeasureSpec(1900, View.MeasureSpec.EXACTLY)
        )
        root.layout(0, 0, 1080, 1900)
        shadowOf(android.os.Looper.getMainLooper()).idle()

        val page = views(activity.window.decorView).filterIsInstance<WrittenPageView>().first()
        val (surah, ayah) = page.firstVerseOnPage() ?: throw AssertionError("the page holds no verse")
        activity.paintVerseHighlight(surah, ayah)
        val text = page.pageText() as? Spannable
            ?: throw AssertionError("the page text is not spannable")
        assertNotNull(text.getSpans(0, text.length, BackgroundColorSpan::class.java).firstOrNull())
    }
}
