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
 * SPEC: every clickable thing on every screen is pressed, and what happened is written down.
 * A control that does nothing at all is the defect this sweep exists to find.
 *
 * Each press gets a fresh screen, so one button cannot change what the next one does.
 * The sweep runs in chunks chosen by BUTTON_CHUNK because Robolectric cannot hold every
 * screen in one JVM.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33], qualifiers = "ar-rEG-w411dp-h891dp-xxhdpi")
class ButtonSweepTest {

    private val context: Context get() = ApplicationProvider.getApplicationContext()
    private val out = File("/tmp/shots").apply { mkdirs() }
    private val chunk: Int = System.getenv("BUTTON_CHUNK")?.toIntOrNull() ?: -1
    private var screenIndex = 0

    private data class Screen(val name: String, val cls: Class<out Activity>, val intent: Intent? = null)

    private fun screens(): List<Screen> = listOf(
        Screen("times", com.gprayer.app.ui.MainActivity::class.java),
        Screen("settings", com.gprayer.app.ui.SettingsActivity::class.java),
        Screen("library", com.gprayer.app.ui.LibraryActivity::class.java),
        Screen("quran", com.gprayer.app.ui.QuranActivity::class.java),
        Screen("tasbih", com.gprayer.app.ui.TasbihActivity::class.java),
        Screen("adhkar", com.gprayer.app.ui.AdhkarChapterActivity::class.java),
        Screen("alarms", com.gprayer.app.ui.AlarmsActivity::class.java),
        Screen("imsakiyya", com.gprayer.app.ui.ImsakiyyaActivity::class.java),
        Screen("khatma", com.gprayer.app.ui.KhatmaActivity::class.java),
        Screen("zakat", com.gprayer.app.ui.ZakatActivity::class.java),
        Screen("hijri", com.gprayer.app.ui.HijriActivity::class.java),
        Screen("month", com.gprayer.app.ui.MonthActivity::class.java),
        Screen("radio", com.gprayer.app.ui.RadioActivity::class.java),
        Screen("names", com.gprayer.app.ui.NamesActivity::class.java),
        Screen("duas", com.gprayer.app.ui.DuasActivity::class.java),
        Screen("ruqya", com.gprayer.app.ui.RuqyaActivity::class.java),
        Screen("hadith-search", com.gprayer.app.ui.HadithSearchActivity::class.java),
        Screen("downloads", com.gprayer.app.ui.DownloadsActivity::class.java),
        Screen("downloads", com.gprayer.app.ui.DownloadsActivity::class.java),
        Screen("citypicker", com.gprayer.app.ui.CityPickerActivity::class.java),
        Screen("qibla", com.gprayer.app.ui.QiblaActivity::class.java),
        Screen("readinglog", com.gprayer.app.ui.ReadingLogActivity::class.java),
        Screen("book-riyad", com.gprayer.app.ui.BookActivity::class.java,
            Intent(context, com.gprayer.app.ui.BookActivity::class.java)
                .putExtra(com.gprayer.app.ui.BookActivity.EXTRA_BOOK, com.gprayer.app.ui.BookActivity.RIYAD)),
        Screen("sunnah", com.gprayer.app.ui.SunnahActivity::class.java),
        Screen("quran-search", com.gprayer.app.ui.QuranSearchActivity::class.java)
    )

    private fun launch(screen: Screen): Activity {
        val controller = if (screen.intent == null) Robolectric.buildActivity(screen.cls)
        else Robolectric.buildActivity(screen.cls, screen.intent)
        val activity = controller.setup().get()
        shadowOf(Looper.getMainLooper()).idle()
        return activity
    }

    private fun clickables(view: View?, out: MutableList<View>) {
        if (view == null || view.visibility != View.VISIBLE) return
        if (view.isClickable || view.hasOnClickListeners()) out.add(view)
        if (view is ViewGroup) for (i in 0 until view.childCount) clickables(view.getChildAt(i), out)
    }

    private fun label(view: View): String = when (view) {
        is TextView -> view.text.toString().take(28)
        else -> view.contentDescription?.toString()?.take(28) ?: view.javaClass.simpleName
    }

    private fun fingerprint(view: View?): String {
        val sb = StringBuilder()
        fun walk(v: View?) {
            if (v == null || v.visibility != View.VISIBLE) return
            if (v is TextView) sb.append(v.text).append('|')
            if (v is ViewGroup) for (i in 0 until v.childCount) walk(v.getChildAt(i))
        }
        walk(view)
        return sb.toString()
    }

    private fun record(line: String) {
        val file = File(out, "buttons.tsv")
        if (!file.exists()) file.writeText("screen\tcontrol\tresult\tdetail\n")
        file.appendText(line + "\n")
    }

    @Test
    fun everyButton() {
        Prefs.init(context)
        Prefs.onboarded = true
        for (screen in screens()) {
            val position = screenIndex++
            if (chunk >= 0 && position % 3 != chunk) continue
            // How many controls the screen has, from a throwaway launch.
            val probe = try {
                launch(screen)
            } catch (t: Throwable) {
                record("${screen.name}\t(screen)\tFAILED\t${t.javaClass.simpleName}: ${t.message}")
                continue
            }
            val probeViews = ArrayList<View>()
            clickables(probe.window.decorView, probeViews)
            val count = probeViews.size
            val labels = probeViews.map { label(it) }
            probe.finish()

            for (i in 0 until count) {
                val activity = try {
                    launch(screen)
                } catch (t: Throwable) {
                    record("${screen.name}\t$i\tFAILED\trelaunch ${t.javaClass.simpleName}")
                    continue
                }
                val views = ArrayList<View>()
                clickables(activity.window.decorView, views)
                val target = views.getOrNull(i)
                if (target == null) {
                    record("${screen.name}\t$i\tMISSING\t")
                    activity.finish()
                    continue
                }
                val name = labels.getOrElse(i) { label(target) }
                val before = fingerprint(activity.window.decorView)
                ShadowDialog.reset()
                var result: String
                var detail = ""
                try {
                    target.performClick()
                    shadowOf(Looper.getMainLooper()).idle()
                    val started = shadowOf(activity).nextStartedActivity
                    val dialog = ShadowDialog.getLatestDialog()
                    val after = fingerprint(activity.window.decorView)
                    result = when {
                        activity.isFinishing -> "CLOSED"
                        started != null -> "NAVIGATES"
                        dialog != null && dialog.isShowing -> "DIALOG"
                        after != before -> "CHANGES"
                        else -> "NO_RESPONSE"
                    }
                    if (started != null) detail = started.component?.className ?: ""
                } catch (t: Throwable) {
                    result = "EXCEPTION"
                    detail = "${t.javaClass.simpleName}: ${t.message}"
                }
                record("${screen.name}\t$i:$name\t$result\t$detail")
                activity.finish()
            }
        }
    }
}
