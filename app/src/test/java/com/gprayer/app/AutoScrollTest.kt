package com.gprayer.app

import android.content.Context
import android.os.Looper
import android.view.View
import android.view.ViewGroup
import android.widget.TextView
import androidx.test.core.app.ApplicationProvider
import com.gprayer.app.core.Prefs
import com.gprayer.app.ui.QuranReaderActivity
import com.gprayer.app.ui.ReaderSheet
import com.gprayer.app.ui.views.LampSwitchView
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowLooper
import java.util.concurrent.TimeUnit

/**
 * SPEC: in the continuous reading the page moves by itself when the reader asks it to, at the
 * speed they chose, and a touch is the reader taking over - the movement stops at once.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33], qualifiers = "ar-rEG-w411dp-h891dp-xxhdpi")
class AutoScrollTest {

    private fun reader(continuous: Boolean): QuranReaderActivity {
        val context = ApplicationProvider.getApplicationContext<Context>()
        Prefs.init(context)
        Prefs.quranContinuous = continuous
        Prefs.quranAutoScroll = 10
        val intent = android.content.Intent(context, QuranReaderActivity::class.java)
            .putExtra(QuranReaderActivity.EXTRA_SURAH, 2)
            .putExtra(QuranReaderActivity.EXTRA_AYAH, 1)
            .putExtra(QuranReaderActivity.EXTRA_PAGE, 2)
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

    private fun texts(view: View): List<String> {
        val out = ArrayList<String>()
        if (view is TextView) out.add(view.text?.toString().orEmpty())
        if (view is ViewGroup) for (i in 0 until view.childCount) out.addAll(texts(view.getChildAt(i)))
        return out
    }

    private fun findText(view: View, text: String): TextView? {
        if (view is TextView && view.text?.toString() == text) return view
        if (view is ViewGroup) for (i in 0 until view.childCount) findText(view.getChildAt(i), text)?.let { return it }
        return null
    }

    private fun lamps(view: View): List<LampSwitchView> {
        val out = ArrayList<LampSwitchView>()
        if (view is LampSwitchView) out.add(view)
        if (view is ViewGroup) for (i in 0 until view.childCount) out.addAll(lamps(view.getChildAt(i)))
        return out
    }

    @Test
    fun theReaderAsksForTheMovementAndThePageFollows() {
        val activity = reader(continuous = true)
        val root = activity.window.decorView
        val list = activity.findViewById<androidx.core.widget.NestedScrollView>(R.id.pageList)
        assertTrue("the continuous sheet is the one on screen", list.visibility == View.VISIBLE)
        assertEquals("it starts still", 0, list.scrollY)
        assertTrue("nothing moves on its own before the reader asks", !activity.isAutoScrolling())

        // the switch is in the reading settings, next to the speed
        activity.openSheet(ReaderSheet.TAB_SETTINGS)
        shadowOf(Looper.getMainLooper()).idle()
        assertTrue("the auto-scroll row is in the settings", texts(root).contains("التمرير التلقائي"))
        // the switch that belongs to the auto-scroll row, not the one that switches the mode
        val label = findText(root, "التمرير التلقائي") ?: throw AssertionError("no auto-scroll label")
        val row = label.parent as? ViewGroup ?: throw AssertionError("the label has no row")
        val lamp = lamps(row).firstOrNull() ?: throw AssertionError("the auto-scroll row has no switch")
        lamp.isChecked = true
        lamp.onToggle?.invoke(true)
        shadowOf(Looper.getMainLooper()).idle()
        assertTrue("the movement is on", activity.isAutoScrolling())

        // one interval at speed 10 is 700ms: the sheet moves down
        ShadowLooper.idleMainLooper(750, TimeUnit.MILLISECONDS)
        shadowOf(Looper.getMainLooper()).idle()
        val afterOne = list.scrollY
        println("after one step: $afterOne")
        assertTrue("the page moved by itself", afterOne > 0)

        ShadowLooper.idleMainLooper(1_500, TimeUnit.MILLISECONDS)
        shadowOf(Looper.getMainLooper()).idle()
        val afterThree = list.scrollY
        println("after three steps: $afterThree")
        assertTrue("it keeps moving", afterThree > afterOne)

        // a touch is the reader taking over
        val down = android.os.SystemClock.uptimeMillis()
        val touch = android.view.MotionEvent.obtain(down, down, android.view.MotionEvent.ACTION_DOWN, 10f, 10f, 0)
        list.dispatchTouchEvent(touch)
        touch.recycle()
        shadowOf(Looper.getMainLooper()).idle()
        assertTrue("the touch stopped it", !activity.isAutoScrolling())
        val stopped = list.scrollY
        ShadowLooper.idleMainLooper(1_500, TimeUnit.MILLISECONDS)
        shadowOf(Looper.getMainLooper()).idle()
        assertEquals("nothing moves after the touch", stopped, list.scrollY)
    }

    @Test
    fun theFasterSpeedMovesFurther() {
        val slow = reader(continuous = true).let { activity ->
            Prefs.quranAutoScroll = 1
            activity.startAutoScroll()
            val list = activity.findViewById<androidx.core.widget.NestedScrollView>(R.id.pageList)
            ShadowLooper.idleMainLooper(2_000, TimeUnit.MILLISECONDS)
            shadowOf(Looper.getMainLooper()).idle()
            activity.stopAutoScroll()
            list.scrollY
        }
        val fast = reader(continuous = true).let { activity ->
            Prefs.quranAutoScroll = 10
            activity.startAutoScroll()
            val list = activity.findViewById<androidx.core.widget.NestedScrollView>(R.id.pageList)
            ShadowLooper.idleMainLooper(2_000, TimeUnit.MILLISECONDS)
            shadowOf(Looper.getMainLooper()).idle()
            activity.stopAutoScroll()
            list.scrollY
        }
        println("slow $slow fast $fast")
        assertTrue("the faster level moves further in the same time: $slow < $fast", fast > slow)
    }
}
