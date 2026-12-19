package com.gprayer.app

import android.app.Activity
import android.content.Context
import android.content.Intent
import android.os.Looper
import android.view.View
import android.view.ViewGroup
import android.widget.TextView
import androidx.test.core.app.ApplicationProvider
import com.gprayer.app.core.AdhkarRepository
import com.gprayer.app.core.Prefs
import com.gprayer.app.ui.AdhkarChapterActivity
import com.gprayer.app.ui.FirstRunActivity
import com.gprayer.app.ui.LibraryActivity
import com.gprayer.app.ui.MainActivity
import com.gprayer.app.ui.MonthActivity
import com.gprayer.app.ui.QuranActivity
import com.gprayer.app.ui.SettingsActivity
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

/**
 * A format placeholder that reaches the screen is a bug the reader sees: "Reminder before prayer:
 * %1$s min". Every screen is walked and every visible text checked for one.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33], qualifiers = "ar-rEG-w411dp-h891dp-xxhdpi")
class PlaceholderLeakTest {

    private val placeholder = Regex("""%[0-9]*\$?[sd]""")

    private fun texts(view: View): List<String> {
        val out = ArrayList<String>()
        if (view is TextView) view.text?.toString()?.let { out.add(it) }
        if (view is ViewGroup) for (i in 0 until view.childCount) out.addAll(texts(view.getChildAt(i)))
        return out
    }

    private fun idle() = shadowOf(Looper.getMainLooper()).idle()

    private fun check(activity: Activity, label: String, leaks: MutableList<String>) {
        idle()
        for (text in texts(activity.window.decorView)) {
            if (placeholder.containsMatchIn(text)) leaks.add("$label: $text")
        }
    }

    @Test
    fun noScreenShowsARawPlaceholder() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        Prefs.init(context)
        Prefs.onboarded = true
        val leaks = ArrayList<String>()

        for (screen in listOf(
            MainActivity::class.java,
            SettingsActivity::class.java,
            LibraryActivity::class.java,
            QuranActivity::class.java,
            MonthActivity::class.java
        )) {
            val built = Robolectric.buildActivity(screen).setup().get()
            check(built, screen.simpleName, leaks)
        }

        val adhkar = Intent(context, AdhkarChapterActivity::class.java)
            .putExtra(AdhkarChapterActivity.EXTRA_ID, AdhkarRepository.MORNING_EVENING)
            .putExtra(AdhkarChapterActivity.EXTRA_TITLE, "أذكار الصباح والمساء")
        check(Robolectric.buildActivity(AdhkarChapterActivity::class.java, adhkar).setup().get(), "Adhkar", leaks)

        // Every first-run step, including the adhan page where the leak was found.
        Prefs.onboarded = false
        Prefs.onboardingStep = 0
        val firstRun = Robolectric.buildActivity(FirstRunActivity::class.java).setup().get()
        for (step in 0 until 6) {
            Prefs.onboardingStep = step
            firstRun.recreate()
            idle()
            check(firstRun, "FirstRun step $step", leaks)
        }

        assertTrue(leaks.joinToString("\n"), leaks.isEmpty())
    }
}
