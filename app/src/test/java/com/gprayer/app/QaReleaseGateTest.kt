package com.gprayer.app

import android.content.Context
import android.os.Looper
import android.view.View
import android.view.ViewGroup
import android.widget.TextView
import androidx.test.core.app.ApplicationProvider
import com.gprayer.app.core.DailyAyah
import com.gprayer.app.core.Prefs
import com.gprayer.app.ui.BottomNav
import com.gprayer.app.ui.LibraryActivity
import com.gprayer.app.ui.MainActivity
import com.gprayer.app.ui.QuranActivity
import com.gprayer.app.ui.QuranActivity
import com.gprayer.app.ui.QuranReaderActivity
import com.gprayer.app.ui.TasbihActivity
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import java.time.LocalDate

/**
 * The five things a five-minute run found broken in 1.0.45. Each test presses the control a
 * finger presses and then says which screen the app actually opened, so a build that only
 * compiles cannot pass them.
 *
 * These are written to fail on the build they describe, and to pass when the app is fixed:
 * none of them is a smoke test and none of them accepts "some screen opened".
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33], qualifiers = "ar-rEG-w411dp-h891dp-xxhdpi")
class QaReleaseGateTest {

    private fun allViews(view: View, out: MutableList<View> = ArrayList()): List<View> {
        out.add(view)
        if (view is ViewGroup) for (i in 0 until view.childCount) allViews(view.getChildAt(i), out)
        return out
    }

    private fun layout(root: View) {
        root.measure(
            View.MeasureSpec.makeMeasureSpec(1080, View.MeasureSpec.EXACTLY),
            View.MeasureSpec.makeMeasureSpec(1900, View.MeasureSpec.EXACTLY)
        )
        root.layout(0, 0, 1080, 1900)
    }

    /** The nearest clickable ancestor of a label: what a finger actually hits. */
    private fun clickableWithText(root: View, text: String): View? {
        val label = allViews(root).filterIsInstance<TextView>()
            .firstOrNull { it.text?.toString()?.contains(text) == true } ?: return null
        var node: View? = label
        while (node != null) {
            if (node.isClickable) return node
            node = node.parent as? View
        }
        return null
    }

    private fun started(activity: android.app.Activity): String? =
        shadowOf(activity).nextStartedActivity?.component?.className

    // 1) A surah in the index opens the reader, never the home screen.
    @Test
    fun tappingASurahInTheIndexOpensTheReader() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        Prefs.init(context)
        val controller = Robolectric.buildActivity(QuranActivity::class.java).setup()
        shadowOf(Looper.getMainLooper()).idle()
        val activity = controller.get()
        val root: View = activity.window.decorView
        layout(root)

        val cell = clickableWithText(root, "الفاتحة")
        assertNotNull("no surah row was drawn on the index: " + allViews(root).filterIsInstance<TextView>().map { it.text?.toString() }, cell)
        cell!!.performClick()
        shadowOf(Looper.getMainLooper()).idle()

        assertEquals(
            "a surah in the index opened the wrong screen",
            QuranReaderActivity::class.java.name,
            started(activity)
        )
    }

    // 2) Back from the reader returns where the reader came from; it does not open a second index.
    @Test
    fun backFromTheReaderOpensNoSecondIndex() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        Prefs.init(context)
        val intent = android.content.Intent(context, QuranReaderActivity::class.java)
            .putExtra(QuranReaderActivity.EXTRA_SURAH, 1)
            .putExtra(QuranReaderActivity.EXTRA_AYAH, 1)
        val controller = Robolectric.buildActivity(QuranReaderActivity::class.java, intent).setup()
        shadowOf(Looper.getMainLooper()).idle()
        val activity = controller.get()

        activity.onBackPressedDispatcher.onBackPressed()
        shadowOf(Looper.getMainLooper()).idle()

        assertNotEquals(
            "back from the reader opened a second index screen",
            QuranActivity::class.java.name,
            started(activity)
        )
        assertTrue("the reader stayed open after back", activity.isFinishing)
    }

    // 3) The verse-of-the-day card opens the verse, and does not crash the app.
    @Test
    fun theVerseOfTheDayCardOpensTheReaderWithoutCrashing() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        Prefs.init(context)
        // The card is drawn from the day's verse; read it first so the card has its listener.
        DailyAyah.get(context, LocalDate.now(Prefs.zone()))

        val controller = Robolectric.buildActivity(MainActivity::class.java).setup()
        shadowOf(Looper.getMainLooper()).idle()
        val activity = controller.get()
        val root: View = activity.window.decorView
        layout(root)

        val card = activity.findViewById<View>(R.id.ayahCard)
        assertNotNull("the verse card is not on the home screen", card)
        card.performClick()
        shadowOf(Looper.getMainLooper()).idle()

        assertEquals(
            "the verse card opened the wrong screen",
            QuranReaderActivity::class.java.name,
            started(activity)
        )
    }

    // 4) A counter with a target stops at that target instead of counting past it.
    @Test
    fun theTasbihDoesNotCountPastItsTarget() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        Prefs.init(context)
        Prefs.tasbihCount = 0
        Prefs.tasbihTarget = 33

        val controller = Robolectric.buildActivity(TasbihActivity::class.java).setup()
        shadowOf(Looper.getMainLooper()).idle()
        val activity = controller.get()
        val root: View = activity.window.decorView
        layout(root)

        val tapArea = activity.findViewById<View>(R.id.tapArea)
        assertNotNull("the counter has no tap area", tapArea)
        repeat(34) { tapArea.performClick() }
        shadowOf(Looper.getMainLooper()).idle()

        assertTrue(
            "the counter went past its target: ${Prefs.tasbihCount} of ${Prefs.tasbihTarget}",
            Prefs.tasbihCount <= Prefs.tasbihTarget
        )
    }

    // 5) The Quran index has one door: the library card and the tab open the same screen.
    @Test
    fun theQuranIndexHasOneDoor() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        Prefs.init(context)
        val controller = Robolectric.buildActivity(LibraryActivity::class.java).setup()
        shadowOf(Looper.getMainLooper()).idle()
        val activity = controller.get()
        val root: View = activity.window.decorView
        layout(root)

        val card = clickableWithText(root, context.getString(R.string.lib_card_quran))
        assertNotNull("the mushaf index card is not on the library screen: " + allViews(root).filterIsInstance<TextView>().map { it.text?.toString() }, card)
        card!!.performClick()
        shadowOf(Looper.getMainLooper()).idle()

        val fromLibrary = started(activity)
        val fromTheTab = BottomNav.target(1).name // 1 = the Quran tab
        assertEquals(
            "the library opens one Quran index and the tab opens another",
            fromTheTab,
            fromLibrary
        )
    }
}
