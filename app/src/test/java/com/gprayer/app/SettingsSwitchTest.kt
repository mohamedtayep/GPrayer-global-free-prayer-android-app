package com.gprayer.app

import android.app.Activity
import android.content.Context
import android.os.Looper
import android.view.View
import android.view.ViewGroup
import androidx.test.core.app.ApplicationProvider
import com.gprayer.app.core.Prefs
import com.gprayer.app.ui.SettingsActivity
import com.gprayer.app.ui.views.LampSwitchView
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import java.io.File

/**
 * SPEC: a settings switch has to flip when it is pressed, and the value has to still be there
 * when the screen is built again. Both halves are checked for every switch on the screen.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33], qualifiers = "ar-rEG-w411dp-h891dp-xxhdpi")
class SettingsSwitchTest {

    private val context: Context get() = ApplicationProvider.getApplicationContext()

    private fun launch(): Activity {
        val activity = Robolectric.buildActivity(SettingsActivity::class.java).setup().get()
        shadowOf(Looper.getMainLooper()).idle()
        return activity
    }

    private fun switches(view: View?, out: MutableList<LampSwitchView>) {
        if (view == null || view.visibility != View.VISIBLE) return
        if (view is LampSwitchView) out.add(view)
        if (view is ViewGroup) for (i in 0 until view.childCount) switches(view.getChildAt(i), out)
    }

    /** The switch's own row title, so a switch is followed by name and not by position. */
    private fun labelOf(switch: LampSwitchView): String {
        var parent = switch.parent as? ViewGroup
        while (parent != null) {
            for (i in 0 until parent.childCount) {
                val child = parent.getChildAt(i)
                if (child is android.widget.TextView && child !== switch && child.text.isNotBlank()) {
                    return child.text.toString()
                }
            }
            parent = parent.parent as? ViewGroup
        }
        return "?"
    }

    private fun byLabel(view: View?, wanted: String): LampSwitchView? {
        val all = ArrayList<LampSwitchView>()
        switches(view, all)
        return all.firstOrNull { labelOf(it) == wanted }
    }

    @Test
    fun everySwitchFlipsAndSticks() {
        Prefs.init(context)
        Prefs.onboarded = true

        val probe = launch()
        val probeSwitches = ArrayList<LampSwitchView>()
        switches(probe.window.decorView, probeSwitches)
        val count = probeSwitches.size
        probe.finish()

        var flipped = 0
        var stuck = 0
        val problems = ArrayList<String>()

        for (i in 0 until count) {
            val activity = launch()
            val list = ArrayList<LampSwitchView>()
            switches(activity.window.decorView, list)
            val view = list.getOrNull(i)
            if (view == null) {
                activity.finish()
                continue
            }
            val name = labelOf(view)
            val before = view.isChecked
            view.performClick()
            shadowOf(Looper.getMainLooper()).idle()
            val after = view.isChecked
            activity.finish()

            if (after != before) flipped++ else problems.add("$name did not flip (stayed $before)")

            // The screen builds its switches from the saved settings: a fresh screen showing the
            // new value means the choice was written down, not just drawn.
            val again = launch()
            val rebuilt = ArrayList<LampSwitchView>()
            switches(again.window.decorView, rebuilt)
            val persisted = byLabel(again.window.decorView, name)?.isChecked
            again.finish()
            if (persisted == after) stuck++ else problems.add("$name not saved (was $after, rebuilt $persisted)")
        }

        val report = File("/tmp/shots/switches.txt")
        report.writeText(
            "switches=$count\nflipped=$flipped\nsaved=$stuck\n" +
                problems.joinToString("\n")
        )
        println("SWITCHES total=$count flipped=$flipped saved=$stuck")
        problems.forEach { println("SWITCH PROBLEM $it") }
        if (problems.isNotEmpty()) throw AssertionError(problems.joinToString("; "))
    }
}
