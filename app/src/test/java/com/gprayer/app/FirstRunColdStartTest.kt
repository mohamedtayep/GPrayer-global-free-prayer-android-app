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
import com.gprayer.app.ui.FirstRunActivity
import com.gprayer.app.ui.MainActivity
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

/**
 * A phone that has just installed the app: no settings, no saved files, no permission granted.
 * The launch has to walk MainActivity -> FirstRunActivity -> the six steps -> MainActivity
 * without throwing, because that is the one path a store install always takes.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33], qualifiers = "ar-rEG-w411dp-h891dp-xxhdpi")
class FirstRunColdStartTest {

    /** Wipe everything the app would have written, the way a fresh install finds it. */
    private fun wipe(context: Context) {
        val dir = context.dataDir
        context.getSharedPreferences("mawaqiti_prefs", Context.MODE_PRIVATE).edit().clear().commit()
        java.io.File(dir, "shared_prefs").listFiles()?.forEach { it.delete() }
        java.io.File(dir, "files").deleteRecursively()
        java.io.File(dir, "cache").deleteRecursively()
        Prefs.init(context)
    }

    private fun views(view: View): List<View> {
        val out = ArrayList<View>()
        out.add(view)
        if (view is ViewGroup) for (i in 0 until view.childCount) out.addAll(views(view.getChildAt(i)))
        return out
    }

    private fun idle() = shadowOf(Looper.getMainLooper()).idle()

    @Test
    fun aFreshInstallReachesTheFirstScreen() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        wipe(context)
        assertFalse("the test did not start from a fresh install", Prefs.onboarded)

        // MainActivity is the launcher: on a fresh install it must survive its own onCreate and
        // hand over to the first-run flow.
        val main = Robolectric.buildActivity(MainActivity::class.java).setup().get()
        idle()
        assertFalse("the home screen died on a fresh install", main.isFinishing)
        val started = shadowOf(main).nextStartedActivity
        assertNotNull("a fresh install did not open the first-run flow", started)
        assertTrue(
            "the first screen is not the first-run flow: ${started.component}",
            started.component?.className == FirstRunActivity::class.java.name
        )
    }

    @Test
    fun theSixFirstRunStepsAllRender() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        wipe(context)
        val controller = Robolectric.buildActivity(FirstRunActivity::class.java).setup()
        val firstRun = controller.get()
        idle()

        for (step in 0 until 6) {
            // Every step paints a title and a sub line; if a step threw, setup or this loop dies.
            val texts = views(firstRun.window.decorView).filterIsInstance<TextView>()
                .map { it.text?.toString().orEmpty() }
            assertTrue("step $step painted nothing", texts.any { it.isNotBlank() })
            val next = views(firstRun.window.decorView).lastOrNull { it.isClickable && it is TextView }
                ?: throw AssertionError("step $step has no way forward")
            next.performClick()
            idle()
        }
        assertTrue("the first-run flow never marked itself done", Prefs.onboarded)

        // And the home screen the flow hands over to has to open cleanly afterwards.
        val main = Robolectric.buildActivity(MainActivity::class.java).setup().get()
        idle()
        assertFalse("the home screen died after the first-run flow", main.isFinishing)
    }

    @Test
    fun theBackgroundWarmupSurvivesAMissingContentFile() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        wipe(context)
        // warm() must never throw even when nothing has been written yet.
        com.gprayer.app.core.QuranDisplay.warm(context)
        com.gprayer.app.core.TranslationRepository.index(context)
        com.gprayer.app.core.TajweedPack.forContext(context)
    }

    @Test
    fun restoredSettingsFromAnOlderVersionStillOpen() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        wipe(context)
        // What Android's own backup puts back after a reinstall: the old keys only, no
        // translationPrimary, no onboarding step, no plan fingerprint.
        context.getSharedPreferences("mawaqiti_prefs", Context.MODE_PRIVATE).edit()
            .putBoolean("onboarded", true)
            .putBoolean("first_run_done", true)
            .putString("city", "الإسكندرية")
            .putString("method", "egyptian")
            .putString("theme", "dark")
            .putString("language", "ar")
            .commit()
        Prefs.init(context)
        assertTrue("the restored settings were not read", Prefs.onboarded)
        val main = Robolectric.buildActivity(MainActivity::class.java).setup().get()
        idle()
        assertFalse("the home screen died on restored settings", main.isFinishing)
    }
}
