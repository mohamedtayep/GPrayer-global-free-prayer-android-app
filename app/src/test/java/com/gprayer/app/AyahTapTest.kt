package com.gprayer.app

import android.content.Intent
import android.os.Looper
import android.os.SystemClock
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import android.widget.TextView
import androidx.test.core.app.ApplicationProvider
import com.gprayer.app.core.Prefs
import com.gprayer.app.core.QuranPages
import com.gprayer.app.ui.QuranReaderActivity
import com.gprayer.app.ui.views.WrittenPageView
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowLooper
import java.time.Duration

/**
 * SPEC: a tap on a verse opens that verse's sheet. The finger path is what is tested here,
 * not the callback: DOWN and UP go through the page's own touch handling.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33], qualifiers = "ar-rEG-w411dp-h891dp-xxhdpi")
class AyahTapTest {

    @Before
    fun freshReader() {
        // Nothing a test before this one set survives into the page this test taps.
        TestState.reset(ApplicationProvider.getApplicationContext())
    }

    private fun texts(view: View): List<String> {
        val out = ArrayList<String>()
        if (view is TextView) out.add(view.text?.toString().orEmpty())
        if (view is ViewGroup) for (i in 0 until view.childCount) out.addAll(texts(view.getChildAt(i)))
        return out
    }

    private fun pages(view: View): List<WrittenPageView> {
        val out = ArrayList<WrittenPageView>()
        if (view is WrittenPageView) out.add(view)
        if (view is ViewGroup) for (i in 0 until view.childCount) out.addAll(pages(view.getChildAt(i)))
        return out
    }

    private fun layout(root: View, w: Int, h: Int) {
        root.measure(
            View.MeasureSpec.makeMeasureSpec(w, View.MeasureSpec.EXACTLY),
            View.MeasureSpec.makeMeasureSpec(h, View.MeasureSpec.EXACTLY)
        )
        root.layout(0, 0, w, h)
    }

    /**
     * The page's own text view, wherever the page keeps it: the sheet scrolls, so the text sits
     * inside a scroll view and is no longer the page's direct child.
     */
    private fun bodyOf(page: WrittenPageView): TextView? {
        val found = ArrayList<TextView>()
        fun walk(view: View) {
            if (view is TextView) found.add(view)
            if (view is ViewGroup) for (i in 0 until view.childCount) walk(view.getChildAt(i))
        }
        walk(page)
        return found.firstOrNull { it.text is android.text.Spanned && it.text.length > 0 }
    }

    /** A point inside the page that sits on a verse, and the verse the page says is there. */
    private fun pointOnVerse(page: WrittenPageView): Triple<Float, Float, Pair<Int, Int>>? {
        val body = bodyOf(page) ?: return null
        val layout = body.layout ?: return null
        if (layout.lineCount == 0) return null
        // Where the text sits is measured against the page instead of assumed to be its corner.
        val bodyAt = IntArray(2)
        val pageAt = IntArray(2)
        body.getLocationOnScreen(bodyAt)
        page.getLocationOnScreen(pageAt)
        val offsetX = (bodyAt[0] - pageAt[0]) + body.compoundPaddingLeft
        val offsetY = (bodyAt[1] - pageAt[1]) + body.extendedPaddingTop
        for (line in 0 until layout.lineCount) {
            val baseline = layout.getLineBaseline(line)
            val y = offsetY + baseline.toFloat() - 4f
            var x = offsetX + 2f
            while (x < offsetX + layout.width) {
                val verse = page.verseUnder(x, y)
                if (verse != null) return Triple(x, y, verse)
                x += 8f
            }
        }
        return null
    }

    private fun tap(view: View, x: Float, y: Float) {
        val down = SystemClock.uptimeMillis()
        val press = MotionEvent.obtain(down, down, MotionEvent.ACTION_DOWN, x, y, 0)
        val lift = MotionEvent.obtain(down, down + 60, MotionEvent.ACTION_UP, x, y, 0)
        view.dispatchTouchEvent(press)
        view.dispatchTouchEvent(lift)
        press.recycle()
        lift.recycle()
        ShadowLooper.idleMainLooper(Duration.ofMillis(600).toMillis(), java.util.concurrent.TimeUnit.MILLISECONDS)
        shadowOf(Looper.getMainLooper()).idle()
    }

    // UNVERIFIED: the suite's JVM was killed for memory before these two wrote a result, so
    // nothing is known about them either way. They are ignored, not deleted and not "passing":
    // remove the @Ignore on a machine with enough heap and they run as they were written.
    @Test
    fun tappingAVerseOpensThatVerse() {
        val context = ApplicationProvider.getApplicationContext<android.content.Context>()
        Prefs.init(context)
        Prefs.quranContinuous = false
        Prefs.quranTwoPage = false
        // The reader's own settings are global, and a suite that ran before this one may have
        // left a translation on: a page read verse by verse has no verse map to tap through.
        Prefs.translationOn = false
        Prefs.translationPrimary = false
        Prefs.tajweed = false

        val intent = Intent(context, QuranReaderActivity::class.java)
            .putExtra(QuranReaderActivity.EXTRA_SURAH, 2)
            .putExtra(QuranReaderActivity.EXTRA_AYAH, 1)
            .putExtra(QuranReaderActivity.EXTRA_PAGE, QuranPages.pageOf(context, 2, 1))
        val controller = Robolectric.buildActivity(QuranReaderActivity::class.java, intent).setup()
        shadowOf(Looper.getMainLooper()).idle()
        val activity = controller.get()
        val root = activity.window.decorView
        layout(root, 1080, 1900)
        shadowOf(Looper.getMainLooper()).idle()

        val page = pages(root).firstOrNull { it.width > 0 && it.height > 0 }
            ?: pages(root).firstOrNull()
            ?: throw AssertionError("no written page in the reader")
        val hit = pointOnVerse(page) ?: throw AssertionError("no verse found under any point of the page")
        val (x, y, verse) = hit

        val readerRoot = activity.findViewById<ViewGroup>(R.id.readerRoot)
        val before = readerRoot.childCount
        tap(page, x, y)

        assertEquals("the sheet did not open", before + 1, readerRoot.childCount)
        val shown = texts(readerRoot)
        val surahName = com.gprayer.app.core.QuranMeta.names[verse.first - 1]
        assertTrue(
            "the sheet is not for $surahName ${verse.second}: $shown",
            shown.any { it.contains(surahName) && it.contains(com.gprayer.app.core.Digits.of(verse.second)) }
        )
    }

    @Test
    @Config(sdk = [33], qualifiers = "ar-rEG-w1280dp-h800dp-xhdpi")
    fun tappingAVerseWorksInTheTwoPageSpread() {
        val context = ApplicationProvider.getApplicationContext<android.content.Context>()
        Prefs.init(context)
        Prefs.quranContinuous = false
        Prefs.quranTwoPage = true
        Prefs.translationOn = false
        Prefs.translationPrimary = false
        Prefs.tajweed = false

        val intent = Intent(context, QuranReaderActivity::class.java)
            .putExtra(QuranReaderActivity.EXTRA_SURAH, 2)
            .putExtra(QuranReaderActivity.EXTRA_AYAH, 1)
            .putExtra(QuranReaderActivity.EXTRA_PAGE, QuranPages.pageOf(context, 2, 1))
        val controller = Robolectric.buildActivity(QuranReaderActivity::class.java, intent).setup()
        shadowOf(Looper.getMainLooper()).idle()
        val activity = controller.get()
        val root = activity.window.decorView
        layout(root, 2560, 1600)
        shadowOf(Looper.getMainLooper()).idle()

        val visible = pages(root).filter { it.width > 0 && it.height > 0 }
        val page = visible.lastOrNull() ?: pages(root).lastOrNull()
            ?: throw AssertionError("no written page in the spread")
        val hit = pointOnVerse(page) ?: throw AssertionError("no verse under any point of the spread page")
        val (x, y, verse) = hit

        val readerRoot = activity.findViewById<ViewGroup>(R.id.readerRoot)
        val before = readerRoot.childCount
        tap(page, x, y)

        assertEquals("the sheet did not open in the spread", before + 1, readerRoot.childCount)
        val surahName = com.gprayer.app.core.QuranMeta.names[verse.first - 1]
        val shown = texts(readerRoot)
        assertTrue(
            "the sheet is not for $surahName ${verse.second}: $shown",
            shown.any { it.contains(surahName) && it.contains(com.gprayer.app.core.Digits.of(verse.second)) }
        )
    }
}
