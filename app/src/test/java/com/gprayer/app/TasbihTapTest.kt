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

    /** مركز المسبحة في إحداثيات الشاشة — الأرقام الثابتة كانت بتقع بره الشاشة. */
    private fun center(a: TasbihActivity): Pair<Float, Float> {
        val beads = a.findViewById<View>(R.id.beads)
        val loc = IntArray(2)
        beads.getLocationInWindow(loc)
        return (loc[0] + beads.width / 2f) to (loc[1] + beads.height / 2f)
    }

    private fun tap(a: TasbihActivity, x: Float? = null, y: Float? = null) {
        val (cx, cy) = center(a)
        val px = x ?: cx
        val py = y ?: cy
        val t = SystemClock.uptimeMillis()
        a.dispatchTouchEvent(MotionEvent.obtain(t, t, MotionEvent.ACTION_DOWN, px, py, 0))
        a.dispatchTouchEvent(MotionEvent.obtain(t, t + 40, MotionEvent.ACTION_UP, px, py, 0))
    }

    private fun swipe(a: TasbihActivity, from: Float, to: Float, y: Float = -1f) {
        if (y > 0f) return swipeAt(a, from, to, y)
        val (cx, cy) = center(a)
        swipeAt(a, cx + from, cx + to, cy)
    }

    private fun swipeAt(a: TasbihActivity, from: Float, to: Float, y: Float) {
        val t = SystemClock.uptimeMillis()
        a.dispatchTouchEvent(MotionEvent.obtain(t, t, MotionEvent.ACTION_DOWN, from, y, 0))
        a.dispatchTouchEvent(MotionEvent.obtain(t, t + 60, MotionEvent.ACTION_MOVE, (from + to) / 2f, y, 0))
        a.dispatchTouchEvent(MotionEvent.obtain(t, t + 120, MotionEvent.ACTION_UP, to, y, 0))
    }

    private fun open(): TasbihActivity {
        Prefs.tasbihGroup = TasbihActivity.GROUP_MORNING
        // أول ذكر في المجموعة عدده ١، فالضغطة الواحدة تكمّله وتنقل للي بعده (قرار محمد:
        // الضغطة اللي تكمّل العدد هي نفسها اللي تنقل). عشان كده بنبدأ من ذكر عدده أكبر من ١.
        Prefs.tasbihIndex = 1
        Prefs.tasbihBead = 0
        val a = Robolectric.buildActivity(TasbihActivity::class.java).setup().get()
        // الشاشة لازم تتعمل لها قياس وترسيم قبل أي لمسة، وإلا مفيش view تحت الإصبع
        val m = a.resources.displayMetrics
        settle(a.window.decorView, m.widthPixels, m.heightPixels)
        return a
    }

    @Test
    fun aTapCountsAndTheCounterShowsIt() {
        val a = open()
        val beads = a.findViewById<TasbihBeadsView>(R.id.beads)
        assertEquals("the chain opens at zero", 0, beads.count)
        assertTrue("the middle of the chain says «٠ من …»", beads.dhikrText.startsWith("\u0660"))
        tap(a)
        assertEquals("a tap on the page must count", 1, Prefs.tasbihBead)
        assertEquals("the beads are drawn at the new count", 1, beads.count)
        assertTrue("the middle of the chain says «١ من …»", beads.dhikrText.startsWith("\u0661"))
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
        swipe(a, 160f, -160f)
        val second = text.text.toString()
        assertTrue("the drag must move to another remembrance", second.isNotEmpty() && second != first)
        swipe(a, -160f, 160f)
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
        val body = a.findViewById<TextView>(R.id.dhikrText)
        val first = body.text.toString()
        val target = 3  // الذكر اللي بنبدأ منه عدده ٣
        // كل ضغطة بتعدّ: العداد بيزيد لحد ما يكمّل الهدف، وبعدها الضغطة اللي تكمّل
        // هي نفسها اللي تنقل للذكر اللي بعده (قرار محمد) — فالمهم إن العدّاد بيتحرك
        // والذكر بيتغيّر، مش إن النص بيتغيّر في كل ضغطة (ذكرين ورا بعض بنفس العدد
        // بيدّوا نفس شكل العداد).
        val seen = mutableListOf<Int>()
        var taps = 0
        while (taps < target + 1 && body.text.toString() == first) {
            tap(a)
            seen.add(Prefs.tasbihBead)
            taps++
        }
        assertEquals("the target is counted tap by tap", listOf(1, 2, 0), seen)
        assertTrue("the tap that finishes the target moves to the next remembrance", body.text.toString() != first)
        assertEquals("the chain restarts at zero on the next one", 0, beads.count)
    }
}
