package com.gprayer.app

import android.os.Looper
import android.view.View
import androidx.core.widget.NestedScrollView
import androidx.test.core.app.ApplicationProvider
import com.gprayer.app.core.Prefs
import com.gprayer.app.ui.QuranReaderActivity
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

/**
 * SPEC: the continuous mode is a real vertical scroll of the 604 pages, not the page turner with
 * a hidden pager behind it: the list is what is on screen, and it moves down the mushaf.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33], qualifiers = "ar-rEG-w411dp-h891dp-xxhdpi")
class ContinuousScrollTest {

    private fun reader(continuous: Boolean): QuranReaderActivity {
        val context = ApplicationProvider.getApplicationContext<android.content.Context>()
        Prefs.init(context)
        Prefs.quranContinuous = continuous
        val intent = android.content.Intent(context, QuranReaderActivity::class.java)
            .putExtra(QuranReaderActivity.EXTRA_PAGE, 2)
        val controller = Robolectric.buildActivity(QuranReaderActivity::class.java, intent).setup()
        shadowOf(Looper.getMainLooper()).idle()
        val activity = controller.get()
        val root: View = activity.window.decorView
        root.measure(
            View.MeasureSpec.makeMeasureSpec(1080, View.MeasureSpec.EXACTLY),
            View.MeasureSpec.makeMeasureSpec(1900, View.MeasureSpec.EXACTLY)
        )
        root.layout(0, 0, 1080, 1900)
        shadowOf(Looper.getMainLooper()).idle()
        return activity
    }

    @Test
    fun continuousModeShowsTheListAndTheListScrolls() {
        val activity = reader(true)
        val list = activity.findViewById<NestedScrollView>(R.id.pageList)
        val pager = activity.findViewById<View>(R.id.pagePager)
        assertEquals("the continuous list is not on screen", View.VISIBLE, list.visibility)
        assertEquals("the page turner is still on screen", View.GONE, pager.visibility)
        assertTrue(
            "the list holds only one screen: range ${list.getChildAt(0).height} in ${list.height}",
            list.getChildAt(0).height > list.height
        )
        val before = list.computeVerticalScrollOffset()
        // The reader's own gesture: a finger down, a drag upwards, a lift.
        val at = android.os.SystemClock.uptimeMillis()
        val x = 540f
        list.dispatchTouchEvent(android.view.MotionEvent.obtain(at, at, android.view.MotionEvent.ACTION_DOWN, x, 1500f, 0))
        var y = 1500f
        var time = at
        repeat(8) {
            time += 20
            y -= 120f
            list.dispatchTouchEvent(android.view.MotionEvent.obtain(at, time, android.view.MotionEvent.ACTION_MOVE, x, y, 0))
        }
        list.dispatchTouchEvent(android.view.MotionEvent.obtain(at, time + 20, android.view.MotionEvent.ACTION_UP, x, y, 0))
        shadowOf(Looper.getMainLooper()).idle()
        list.measure(
            View.MeasureSpec.makeMeasureSpec(list.width, View.MeasureSpec.EXACTLY),
            View.MeasureSpec.makeMeasureSpec(list.height, View.MeasureSpec.EXACTLY)
        )
        list.layout(list.left, list.top, list.right, list.bottom)
        shadowOf(Looper.getMainLooper()).idle()
        val after = list.computeVerticalScrollOffset()
        assertTrue("the list did not move: offset stayed at $before", after > before)
    }

    @Test
    fun turningItOffPutsThePagerBack() {
        val activity = reader(false)
        val list = activity.findViewById<NestedScrollView>(R.id.pageList)
        val pager = activity.findViewById<View>(R.id.pagePager)
        assertEquals("the list is still on screen", View.GONE, list.visibility)
        assertEquals("the page turner is not on screen", View.VISIBLE, pager.visibility)
    }
}
