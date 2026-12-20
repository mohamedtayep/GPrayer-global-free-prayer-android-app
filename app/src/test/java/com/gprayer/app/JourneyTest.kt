package com.gprayer.app

import android.app.Activity
import android.content.Context
import android.content.Intent
import android.os.Looper
import android.view.View
import android.view.ViewGroup
import android.widget.TextView
import androidx.test.core.app.ApplicationProvider
import com.gprayer.app.core.Prefs
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowDialog
import java.io.File

/**
 * SPEC: a journey, not a screen list. The first run is walked to the end with a real choice at
 * every step, then the settings are actually changed through their own rows, the mushaf is
 * turned three pages and marked, and the tasbih counts. Every action records what happened.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [31], qualifiers = "ar-rEG-w411dp-h891dp-xxhdpi")
class JourneyTest {

    private val context: Context get() = ApplicationProvider.getApplicationContext()
    private val out = File("/tmp/shots").apply { mkdirs() }
    private val rows = ArrayList<String>()

    private fun record(name: String, result: String, detail: String = "") {
        rows.add("$name\t$result\t$detail")
        val file = File(out, "journey.tsv")
        file.writeText("action\tresult\tdetail\n" + rows.joinToString("\n") + "\n")
    }

    private fun texts(view: View?): String {
        val sb = StringBuilder()
        fun walk(v: View?) {
            if (v == null || v.visibility != View.VISIBLE) return
            if (v is TextView) sb.append(v.text).append('|')
            if (v is ViewGroup) for (i in 0 until v.childCount) walk(v.getChildAt(i))
        }
        walk(view)
        return sb.toString()
    }

    private fun clickableWithText(root: View?, text: String): View? {
        var found: View? = null
        fun walk(v: View?) {
            if (v == null || found != null || v.visibility != View.VISIBLE) return
            if (v is TextView && v.text.contains(text)) {
                var parent: View? = v
                while (parent != null) {
                    if (parent.isClickable || parent.hasOnClickListeners()) {
                        found = parent
                        return
                    }
                    parent = parent.parent as? View
                }
            }
            if (v is ViewGroup) for (i in 0 until v.childCount) walk(v.getChildAt(i))
        }
        walk(root)
        return found
    }

    /** Clicks the first row of whatever dialog is open, the way a finger would. */
    private fun acceptDialog(): String {
        val dialog = ShadowDialog.getLatestDialog() ?: return "no dialog"
        val window = dialog.window ?: return "dialog without window"
        val rootView = window.decorView
        val first = clickableWithText(rootView, "")
        return if (first != null) {
            first.performClick()
            shadowOf(Looper.getMainLooper()).idle()
            "clicked '${(first as? TextView)?.text}'"
        } else {
            "dialog opened: ${texts(rootView).take(80)}"
        }
    }

    private fun step(name: String, action: () -> String) {
        try {
            record(name, "OK", action())
        } catch (t: Throwable) {
            record(name, "FAILED", "${t.javaClass.simpleName}: ${t.message}")
        }
    }

    @Test
    fun theWholeJourney() {
        Prefs.init(context)
        Prefs.onboarded = false
        Prefs.firstRunDone = false
        Prefs.onboardingStep = 0

        // 1 — the first run, with a real choice at every step.
        val tour = Robolectric.buildActivity(com.gprayer.app.ui.FirstRunActivity::class.java).setup()
        shadowOf(Looper.getMainLooper()).idle()
        val tourActivity = tour.get()
        for (stepIndex in 0 until 5) {
            step("firstrun-$stepIndex") {
                val next = clickableWithText(tourActivity.window.decorView, "\u2713")
                    ?: clickableWithText(tourActivity.window.decorView, tourActivity.getString(R.string.first_run_done))
                    ?: throw AssertionError("no tick on step $stepIndex")
                // Pick the second option of the step when the step offers choices, then confirm.
                val body = tourActivity.window.decorView
                val second = secondChoice(body)
                second?.performClick()
                shadowOf(Looper.getMainLooper()).idle()
                next.performClick()
                shadowOf(Looper.getMainLooper()).idle()
                "step=${Prefs.onboardingStep} finishing=${tourActivity.isFinishing}"
            }
        }
        step("firstrun-arrived") {
            val started = shadowOf(tourActivity).nextStartedActivity
            if (started == null) throw AssertionError("the tour did not open the app")
            started.component?.className ?: ""
        }

        // 2 — the settings rows, each opened and answered.
        Prefs.onboarded = true
        val settings = Robolectric.buildActivity(com.gprayer.app.ui.SettingsActivity::class.java).setup()
        shadowOf(Looper.getMainLooper()).idle()
        val settingsActivity = settings.get()
        val rowsToTry = listOf(
            R.string.city_label, R.string.method_title, R.string.adhan_sound,
            R.string.pre_alert_row, R.string.theme_title, R.string.time_format_title,
            R.string.language_title, R.string.madhab_title, R.string.highlat_title
        )
        for (row in rowsToTry) {
            val label = settingsActivity.getString(row)
            step("settings:$label") {
                val view = clickableWithText(settingsActivity.window.decorView, label)
                    ?: throw AssertionError("row not found")
                ShadowDialog.reset()
                view.performClick()
                shadowOf(Looper.getMainLooper()).idle()
                val dialog = ShadowDialog.getLatestDialog()
                if (dialog == null) return@step "no dialog"
                val accepted = acceptDialog()
                // Rebuild the screen so the next row is looked up on a fresh tree.
                settingsActivity.recreate()
                shadowOf(Looper.getMainLooper()).idle()
                accepted
            }
        }

        // 3 — the mushaf: three pages, then a mark.
        val readerIntent = Intent(context, com.gprayer.app.ui.QuranReaderActivity::class.java).apply {
            putExtra(com.gprayer.app.ui.QuranReaderActivity.EXTRA_SURAH, 1)
            putExtra(com.gprayer.app.ui.QuranReaderActivity.EXTRA_AYAH, 1)
            putExtra(com.gprayer.app.ui.QuranReaderActivity.EXTRA_PAGE, 1)
        }
        val reader = Robolectric.buildActivity(com.gprayer.app.ui.QuranReaderActivity::class.java, readerIntent).setup()
        for (i in 0 until 20) {
            shadowOf(Looper.getMainLooper()).idle()
            Thread.sleep(100)
        }
        val readerActivity = reader.get()
        for (page in 2..3) {
            step("reader:page-$page") {
                val pager = readerActivity.findViewById<androidx.viewpager2.widget.ViewPager2>(R.id.pagePager)
                    ?: throw AssertionError("no pager")
                pager.setCurrentItem(page - 1, false)
                shadowOf(Looper.getMainLooper()).idle()
                Thread.sleep(300)
                shadowOf(Looper.getMainLooper()).idle()
                "currentItem=${pager.currentItem} childCount=${pager.childCount}"
            }
        }
        step("reader:marks") {
            val marks = Robolectric.buildActivity(
                com.gprayer.app.ui.ReadingLogActivity::class.java,
                Intent(context, com.gprayer.app.ui.ReadingLogActivity::class.java)
                    .putExtra(com.gprayer.app.ui.ReadingLogActivity.EXTRA_MARKS_ONLY, true)
            ).setup()
            shadowOf(Looper.getMainLooper()).idle()
            val shown = texts(marks.get().window.decorView)
            marks.get().finish()
            "marks screen texts=${shown.take(60)}"
        }

        // 4 — the tasbih: pick a dhikr, count five, reset.
        step("tasbih:pick-and-count") {
            val tasbih = Robolectric.buildActivity(com.gprayer.app.ui.TasbihActivity::class.java).setup()
            shadowOf(Looper.getMainLooper()).idle()
            val activity = tasbih.get()
            val pick = clickableWithText(activity.window.decorView, activity.getString(R.string.tasbih_pick))
                ?: throw AssertionError("no picker")
            pick.performClick()
            shadowOf(Looper.getMainLooper()).idle()
            val dialog = ShadowDialog.getLatestDialog()
            val items = dialog?.window?.decorView
            val first = items?.let { clickableWithText(it, "") }
            first?.performClick()
            shadowOf(Looper.getMainLooper()).idle()
            val counter = activity.findViewById<View>(R.id.tapArea) ?: throw AssertionError("no counter")
            repeat(5) { counter.performClick() }
            shadowOf(Looper.getMainLooper()).idle()
            val total = Prefs.tasbihCount
            activity.finish()
            "count after five taps=$total"
        }
    }

    /** The second clickable row inside the step body, if the step offers choices. */
    private fun secondChoice(root: View?): View? {
        val found = ArrayList<View>()
        fun walk(v: View?) {
            if (v == null || v.visibility != View.VISIBLE) return
            if (v is TextView && (v.isClickable || v.hasOnClickListeners()) && v.text.isNotBlank()) found.add(v)
            if (v is ViewGroup) for (i in 0 until v.childCount) walk(v.getChildAt(i))
        }
        walk(root)
        return found.getOrNull(1)
    }
}
