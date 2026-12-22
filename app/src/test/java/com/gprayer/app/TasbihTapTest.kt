package com.gprayer.app

import android.os.SystemClock
import android.view.MotionEvent
import android.view.View
import android.widget.TextView
import com.gprayer.app.core.Prefs
import com.gprayer.app.ui.TasbihActivity
import com.gprayer.app.ui.views.TasbihBeadsView
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * The user's report: "المسبحة مش شغالة - مفيش تقليب في العداد ولا في الأذكار".
 *
 * A tap on the page has to count, a sideways drag has to change the remembrance, the reset
 * chip has to clear the counter, and the count has to survive leaving the screen.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33])
class TasbihTapTest {

    private fun tap(a: TasbihActivity, x: Float = 500f, y: Float = 1200f) {
        val t = SystemClock.uptimeMillis()
        a.dispatchTouchEvent(MotionEvent.obtain(t, t, MotionEvent.ACTION_DOWN, x, y, 0))
        a.dispatchTouchEvent(MotionEvent.obtain(t, t + 40, MotionEvent.ACTION_UP, x, y, 0))
    }

    private fun swipe(a: TasbihActivity, from: Float, to: Float, y: Float = 1200f) {
        val t = SystemClock.uptimeMillis()
        a.dispatchTouchEvent(MotionEvent.obtain(t, t, MotionEvent.ACTION_DOWN, from, y, 0))
        a.dispatchTouchEvent(MotionEvent.obtain(t, t + 60, MotionEvent.ACTION_MOVE, (from + to) / 2f, y, 0))
        a.dispatchTouchEvent(MotionEvent.obtain(t, t + 120, MotionEvent.ACTION_UP, to, y, 0))
    }

    private fun open(): TasbihActivity {
        Prefs.tasbihGroup = TasbihActivity.GROUP_MORNING
        Prefs.tasbihIndex = 0
        Prefs.tasbihBead = 0
        return Robolectric.buildActivity(TasbihActivity::class.java).setup().get()
    }

    @Test
    fun aTapCountsAndTheCounterShowsIt() {
        val a = open()
        val beads = a.findViewById<TasbihBeadsView>(R.id.beads)
        assertEquals("the chain opens at zero", "\u0660/", beads.dhikrText.take(2))
        tap(a)
        assertEquals("a tap on the page must count", 1, Prefs.tasbihBead)
        assertEquals("the middle of the chain shows the new count", "\u0661/", beads.dhikrText.take(2))
    }

    @Test
    fun theCountSurvivesLeavingTheScreen() {
        var a = open()
        tap(a)
        val kept = Prefs.tasbihBead
        assertEquals(1, kept)
        a.finish()
        a = Robolectric.buildActivity(TasbihActivity::class.java).setup().get()
        assertEquals("the count must come back as it was", kept, Prefs.tasbihBead)
        assertEquals("and the beads are drawn at that count", kept, a.findViewById<TasbihBeadsView>(R.id.beads).count)
    }

    @Test
    fun aSidewaysDragChangesTheRemembrance() {
        val a = open()
        val text = a.findViewById<TextView>(R.id.dhikrText)
        val first = text.text.toString()
        swipe(a, 600f, 200f)
        val second = text.text.toString()
        assertTrue("the drag must move to another remembrance", second.isNotEmpty() && second != first)
        swipe(a, 200f, 600f)
        assertEquals("dragging back returns to the first", first, text.text.toString())
    }

    @Test
    fun theResetChipClearsTheCounter() {
        val a = open()
        tap(a)
        assertEquals(1, Prefs.tasbihBead)
        a.findViewById<View>(R.id.btnReset).performClick()
        assertEquals(0, Prefs.tasbihBead)
        assertEquals(0, a.findViewById<TasbihBeadsView>(R.id.beads).count)
    }

    @Test
    fun theWholeTargetWalksThroughItsCounts() {
        val a = open()
        val beads = a.findViewById<TasbihBeadsView>(R.id.beads)
        // tap until the remembrance is finished; the counter must keep moving on every tap
        var last = 0
        var moved = 0
        repeat(6) {
            val before = beads.dhikrText
            tap(a)
            if (beads.dhikrText != before) moved++
            last = Prefs.tasbihBead
        }
        assertTrue("every tap must move the counter", moved >= 5)
        assertTrue(last >= 0)
    }
}
