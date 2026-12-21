package com.gprayer.app

import android.app.Activity
import android.content.Context
import android.view.View
import android.view.ViewGroup
import android.widget.TextView
import androidx.test.core.app.ApplicationProvider
import com.gprayer.app.core.Prefs
import com.gprayer.app.ui.AlarmsActivity
import com.gprayer.app.ui.DuasActivity
import com.gprayer.app.ui.LibraryActivity
import com.gprayer.app.ui.QuranActivity
import com.gprayer.app.ui.QuranIndexActivity
import com.gprayer.app.ui.SettingsActivity
import com.gprayer.app.ui.SunnahActivity
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

/**
 * SPEC: a screen that cannot be reached does not exist. Each of these is opened by a real
 * click from the screen that owns it, not by launching the activity directly.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33], qualifiers = "ar-rEG-w411dp-h891dp-xxhdpi")
class ScreenReachTest {

    private fun allViews(view: View): List<View> {
        val out = ArrayList<View>()
        out.add(view)
        if (view is ViewGroup) for (i in 0 until view.childCount) out.addAll(allViews(view.getChildAt(i)))
        return out
    }

    /** The nearest clickable ancestor of the text, which is what a finger actually hits. */
    private fun clickableWithText(root: View, text: String): View? {
        val label = allViews(root).filterIsInstance<TextView>().firstOrNull { it.text?.toString() == text } ?: return null
        var node: View? = label
        while (node != null) {
            if (node.isClickable) return node
            node = node.parent as? View
        }
        return null
    }

    private fun started(activity: Activity): String? =
        shadowOf(activity).nextStartedActivity?.component?.className

    @Test
    fun theSearchOpensFromTheQuranTab() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        Prefs.init(context)
        val activity = Robolectric.buildActivity(QuranActivity::class.java).setup().get()
        activity.findViewById<View>(R.id.quranSearchBox).performClick()
        assertEquals(com.gprayer.app.ui.QuranSearchActivity::class.java.name, started(activity))
    }

    @Test
    fun theReadingLogOpensFromTheQuranTab() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        Prefs.init(context)
        val activity = Robolectric.buildActivity(QuranActivity::class.java).setup().get()
        activity.findViewById<View>(R.id.btnLog).performClick()
        assertEquals(com.gprayer.app.ui.ReadingLogActivity::class.java.name, started(activity))
    }

    @Test
    fun duasAndSunnahOpenFromTheLibrary() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        Prefs.init(context)

        val duas = Robolectric.buildActivity(LibraryActivity::class.java).setup().get()
        val duasRow = clickableWithText(duas.window.decorView, duas.getString(R.string.lib_row_duas))
            ?: throw AssertionError("no duas row on the library home")
        duasRow.performClick()
        assertEquals(DuasActivity::class.java.name, started(duas))

        val sunnah = Robolectric.buildActivity(LibraryActivity::class.java).setup().get()
        val sunnahRow = clickableWithText(sunnah.window.decorView, sunnah.getString(R.string.lib_row_sunnah_books))
            ?: throw AssertionError("no sunnah row on the library home")
        sunnahRow.performClick()
        assertEquals(SunnahActivity::class.java.name, started(sunnah))
    }

    @Test
    fun theNotificationsScreenOpensFromSettings() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        Prefs.init(context)
        val activity = Robolectric.buildActivity(SettingsActivity::class.java).setup().get()
        val row = clickableWithText(activity.window.decorView, activity.getString(R.string.alarms_title))
            ?: throw AssertionError("no notifications row in settings")
        row.performClick()
        assertEquals(AlarmsActivity::class.java.name, started(activity))
    }
}
