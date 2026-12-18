package com.gprayer.app

import android.content.Intent
import android.view.View
import android.view.ViewGroup
import android.widget.TextView
import androidx.test.core.app.ApplicationProvider
import com.gprayer.app.core.AdhkarCounts
import com.gprayer.app.core.AdhkarRepository
import com.gprayer.app.core.Prefs
import com.gprayer.app.ui.AdhkarChapterActivity
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

/**
 * SPEC: the count belongs to the dhikr. Tapping three times and then recreating the screen
 * (which is what closing it and coming back does) must still show three.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33], qualifiers = "ar-rEG-w411dp-h891dp-xxhdpi")
class AdhkarScreenCounterTest {

    private fun allViews(view: View): List<View> {
        val out = ArrayList<View>()
        out.add(view)
        if (view is ViewGroup) for (i in 0 until view.childCount) out.addAll(allViews(view.getChildAt(i)))
        return out
    }

    /** The small counter beside a remembrance: clickable, and its label carries a slash. */
    private fun counters(root: View): List<TextView> =
        allViews(root).filterIsInstance<TextView>().filter { it.isClickable && it.text.contains("/") }

    private fun open(): AdhkarChapterActivity {
        val context = ApplicationProvider.getApplicationContext<android.content.Context>()
        Prefs.init(context)
        val intent = Intent(context, AdhkarChapterActivity::class.java)
            .putExtra(AdhkarChapterActivity.EXTRA_ID, AdhkarRepository.MORNING_EVENING)
            .putExtra(AdhkarChapterActivity.EXTRA_TITLE, "أذكار الصباح والمساء")
        val controller = Robolectric.buildActivity(AdhkarChapterActivity::class.java, intent).setup()
        shadowOf(android.os.Looper.getMainLooper()).idle()
        return controller.get()
    }

    @Test
    fun threeTapsSurviveRecreatingTheScreen() {
        val context = ApplicationProvider.getApplicationContext<android.content.Context>()
        Prefs.init(context)
        AdhkarCounts.clearChapter(context, AdhkarRepository.MORNING_EVENING)

        val activity = open()
        val before = counters(activity.window.decorView)
        assertTrue("no counter on the chapter screen", before.isNotEmpty())

        // The first remembrance whose label actually carries a count out of its total.
        val target = before.firstOrNull { it.text.contains("/") && !it.text.startsWith("٠") }
            ?: before.first()
        val labelBefore = target.text.toString()
        repeat(3) { target.performClick() }
        val labelAfterTaps = target.text.toString()
        assertTrue("the taps did not change the counter: $labelAfterTaps", labelAfterTaps != labelBefore)

        val again = open()
        val labels = counters(again.window.decorView).map { it.text.toString() }
        assertTrue(
            "the count is not there after reopening: $labels",
            labels.contains(labelAfterTaps)
        )

        AdhkarCounts.clearChapter(context, AdhkarRepository.MORNING_EVENING)
    }
}
