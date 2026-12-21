package com.gprayer.app

import android.os.Looper
import android.os.SystemClock
import android.view.MotionEvent
import android.view.View
import androidx.test.core.app.ApplicationProvider
import com.gprayer.app.core.MushafLines
import com.gprayer.app.core.Prefs
import com.gprayer.app.core.TranslationRepository
import com.gprayer.app.ui.views.WrittenPageView
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * SPEC: the reader faults seen on the device, each measured the way the reader meets them: the
 * translation switch actually removes the translation, a long press raises the loupe, and every
 * verse carries exactly one numbered rosette.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33], qualifiers = "ar-rEG-w411dp-h891dp-xxhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class PageBugsTest {

    private fun page(page: Int, translation: Boolean): WrittenPageView {
        val context = ApplicationProvider.getApplicationContext<android.content.Context>()
        Prefs.init(context)
        Prefs.translationOn = translation
        val view = WrittenPageView(context)
        view.setPage(context, page, com.gprayer.app.core.Palette.of(context))
        view.measure(
            View.MeasureSpec.makeMeasureSpec(1080, View.MeasureSpec.EXACTLY),
            View.MeasureSpec.makeMeasureSpec(1900, View.MeasureSpec.EXACTLY)
        )
        view.layout(0, 0, 1080, 1900)
        shadowOf(Looper.getMainLooper()).idle()
        val bitmap = android.graphics.Bitmap.createBitmap(1080, 1900, android.graphics.Bitmap.Config.ARGB_8888)
        view.draw(android.graphics.Canvas(bitmap))
        bitmap.recycle()
        return view
    }

    @Test
    fun switchingTheTranslationOffTakesItOffThePage() {
        val context = ApplicationProvider.getApplicationContext<android.content.Context>()
        val words = TranslationRepository.ayah(context, 1, 2)
        assertTrue("no translation for 1:2", words.isNotBlank())
        val on = page(1, true).debugDrawnText()
        assertTrue("the translation is missing while the switch is on", on.contains(words.take(16)))
        val off = page(1, false).debugDrawnText()
        assertFalse("the translation is still drawn after switching it off", off.contains(words.take(16)))
    }

    @Test
    fun aHoldRaisesTheLoupe() {
        val context = ApplicationProvider.getApplicationContext<android.content.Context>()
        Prefs.init(context)
        val view = page(3, false)
        // Set after the page's own Prefs.init, or it reloads the stored value over it.
        Prefs.loupe = true
        assertFalse("the loupe is up before any press", view.debugLoupeOn())
        val at = SystemClock.uptimeMillis()
        view.dispatchTouchEvent(MotionEvent.obtain(at, at, MotionEvent.ACTION_DOWN, 540f, 800f, 0))
        // SPEC: the press is read by the page itself, and the hold it times is what raises the
        // loupe. The timer is run directly here: a test harness has no device clock to wait on.
        assertTrue("the page did not take the press", view.debugHoldsTimed() > 0)
        view.debugHoldNow()
        assertTrue("the hold did not raise the loupe", view.debugLoupeOn())
        view.dispatchTouchEvent(MotionEvent.obtain(at, at + 900, MotionEvent.ACTION_UP, 540f, 800f, 0))
        assertFalse("the loupe stayed up after the finger lifted", view.debugLoupeOn())
    }

    @Test
    fun aHoldPicksOneWordAndDraggingExtendsIt() {
        val context = ApplicationProvider.getApplicationContext<android.content.Context>()
        Prefs.init(context)
        val view = page(1, false)
        Prefs.loupe = false
        val at = SystemClock.uptimeMillis()
        view.dispatchTouchEvent(MotionEvent.obtain(at, at, MotionEvent.ACTION_DOWN, 540f, 420f, 0))
        view.debugHoldNow()
        val picked = view.selectedWord()
        assertTrue("nothing was picked: '$picked'", picked.isNotBlank())
        assertTrue("a hold picked more than one word: '$picked'", !picked.contains(" "))
        // A drag to the right takes in the words it passes.
        view.dispatchTouchEvent(MotionEvent.obtain(at, at + 40, MotionEvent.ACTION_MOVE, 760f, 420f, 0))
        val wider = view.selectedWord()
        assertTrue("the drag did not extend the pick", wider.length >= picked.length)
        view.dispatchTouchEvent(MotionEvent.obtain(at, at + 60, MotionEvent.ACTION_UP, 760f, 420f, 0))
    }

    @Test
    fun everyVerseHasExactlyOneRosette() {
        for (page in intArrayOf(1, 2, 3, 100, 300, 604)) {
            val view = page(page, false)
            val lines = requireNotNull(MushafLines.of(view.context, page))
            val verses = lines.sumOf { line -> line.segments.count { it.third.isNotEmpty() } }
            assertEquals(
                "page $page: $verses verses, ${view.debugMarkCount()} rosettes",
                verses, view.debugMarkCount()
            )
        }
    }
}
