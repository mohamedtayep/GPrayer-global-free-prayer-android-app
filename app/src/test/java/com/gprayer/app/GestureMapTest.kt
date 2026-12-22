package com.gprayer.app

import android.os.Looper
import android.os.SystemClock
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import androidx.test.core.app.ApplicationProvider
import com.gprayer.app.core.AppTheme
import com.gprayer.app.core.Prefs
import com.gprayer.app.ui.QuranReaderActivity
import com.gprayer.app.ui.views.WrittenPageView
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import java.time.Duration

/**
 * SPEC (محمد): one page, four gestures, no overlap. A tap opens the verse, a hold selects a
 * word, two taps mark the page, two fingers pinch. Each gesture is proved alone, and the wrong
 * gesture is proved not to fire.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33], qualifiers = "ar-rEG-w411dp-h891dp-xxhdpi")
class GestureMapTest {

    private fun idle(millis: Long) = shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(millis))

    private fun reader(): Pair<QuranReaderActivity, WrittenPageView> {
        val context = ApplicationProvider.getApplicationContext<android.content.Context>()
        Prefs.init(context)
        Prefs.language = "ar"
        Prefs.theme = AppTheme.WHITE
        Prefs.loupe = false
        val activity = Robolectric.buildActivity(QuranReaderActivity::class.java).setup().get()
        idle(50)
        val root = activity.window.decorView
        val metrics = activity.resources.displayMetrics
        root.measure(
            View.MeasureSpec.makeMeasureSpec(metrics.widthPixels, View.MeasureSpec.EXACTLY),
            View.MeasureSpec.makeMeasureSpec(metrics.heightPixels, View.MeasureSpec.EXACTLY)
        )
        root.layout(0, 0, metrics.widthPixels, metrics.heightPixels)
        idle(50)
        val page = findPage(root) ?: throw AssertionError("no written page on the screen")
        return activity to page
    }

    private fun findPage(view: View): WrittenPageView? {
        if (view is WrittenPageView && view.width > 0 && view.height > 0) return view
        if (view is ViewGroup) {
            for (i in 0 until view.childCount) findPage(view.getChildAt(i))?.let { return it }
        }
        return null
    }

    /** A point on the page that sits inside a verse. */
    private fun pointInVerse(page: WrittenPageView): Pair<Float, Float> {
        for (row in 1..12) {
            val y = page.height * row / 13f
            for (col in 1..6) {
                val x = page.width * col / 7f
                if (page.verseAtForTest(x, y) != null) return x to y
            }
        }
        throw AssertionError("no verse could be found on the page")
    }

    private fun send(view: View, action: Int, x: Float, y: Float, downTime: Long, at: Long) {
        val event = MotionEvent.obtain(downTime, at, action, x, y, 0)
        view.dispatchTouchEvent(event)
        event.recycle()
    }

    private fun tap(view: View, x: Float, y: Float) {
        val down = SystemClock.uptimeMillis()
        send(view, MotionEvent.ACTION_DOWN, x, y, down, down)
        send(view, MotionEvent.ACTION_UP, x, y, down, down + 40)
        idle(60)
    }

    private fun twoFingers(view: View, action: Int, x1: Float, y1: Float, x2: Float, y2: Float) {
        val props = arrayOf(
            MotionEvent.PointerProperties().apply { id = 0; toolType = MotionEvent.TOOL_TYPE_FINGER },
            MotionEvent.PointerProperties().apply { id = 1; toolType = MotionEvent.TOOL_TYPE_FINGER }
        )
        val coords = arrayOf(
            MotionEvent.PointerCoords().apply { x = x1; y = y1; pressure = 1f; size = 1f },
            MotionEvent.PointerCoords().apply { x = x2; y = y2; pressure = 1f; size = 1f }
        )
        val now = SystemClock.uptimeMillis()
        val event = MotionEvent.obtain(
            now, now, action, 2, props, coords, 0, 0, 1f, 1f, 0, 0, 0, 0
        )
        view.dispatchTouchEvent(event)
        event.recycle()
    }

    @Test
    fun aTapOpensTheVerse() {
        val (activity, page) = reader()
        val (x, y) = pointInVerse(page)
        tap(page, x, y)
        idle(300)
        assertTrue("a tap on a verse opens its sheet", activity.isVerseSheetOpenForTest())
    }

    @Test
    fun aDoubleTapMarksThePageAndOpensNoSheet() {
        val (activity, page) = reader()
        val (x, y) = pointInVerse(page)
        tap(page, x, y)
        idle(60) // inside the window: this is the second tap of a double tap
        tap(page, x, y)
        idle(400)
        assertFalse("a double tap never opens the verse sheet", activity.isVerseSheetOpenForTest())
        val toast = org.robolectric.shadows.ShadowToast.getTextOfLatestToast()
        assertEquals("a double tap marks the page", activity.getString(R.string.bookmark_saved), toast)
    }

    @Test
    fun aHoldSelectsAWordAndTheTapAfterItOpensNothing() {
        val (activity, page) = reader()
        val (x, y) = pointInVerse(page)
        val down = SystemClock.uptimeMillis()
        send(page, MotionEvent.ACTION_DOWN, x, y, down, down)
        idle(500) // past the hold
        send(page, MotionEvent.ACTION_UP, x, y, down, down + 520)
        idle(400)
        assertTrue("a hold picks a word", page.selectedWordForTest().isNotEmpty())
        assertFalse("the hold is not a tap: no sheet", activity.isVerseSheetOpenForTest())
        assertFalse(
            "no mark from a hold",
            org.robolectric.shadows.ShadowToast.getTextOfLatestToast() == activity.getString(R.string.bookmark_saved)
        )
    }

    @Test
    fun twoFingersSelectNothingAndMarkNothing() {
        val (activity, page) = reader()
        val (x, y) = pointInVerse(page)
        twoFingers(page, MotionEvent.ACTION_DOWN, x, y, x + 60f, y + 60f)
        twoFingers(page, MotionEvent.ACTION_POINTER_DOWN, x, y, x + 60f, y + 60f)
        idle(600) // long enough for a hold, if the page were reading one finger
        twoFingers(page, MotionEvent.ACTION_POINTER_UP, x, y, x + 60f, y + 60f)
        twoFingers(page, MotionEvent.ACTION_UP, x, y, x + 60f, y + 60f)
        idle(400)
        assertTrue("two fingers pick no word", page.selectedWordForTest().isEmpty())
        assertFalse("two fingers open no sheet", activity.isVerseSheetOpenForTest())
        assertFalse(
            "two fingers mark nothing",
            org.robolectric.shadows.ShadowToast.getTextOfLatestToast() == activity.getString(R.string.bookmark_saved)
        )
        assertNotNull(page)
    }
}
