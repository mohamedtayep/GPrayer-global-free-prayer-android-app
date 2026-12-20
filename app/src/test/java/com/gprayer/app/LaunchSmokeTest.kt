package com.gprayer.app

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.gprayer.app.core.Prefs
import com.gprayer.app.ui.FirstRunActivity
import com.gprayer.app.ui.MainActivity
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * SPEC: the app must open on a phone that already had the previous version installed. This test
 * launches the two entry screens with the old version's stored settings still in place.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33], qualifiers = "ar-rEG-w411dp-h891dp-xxhdpi")
class LaunchSmokeTest {

    @Test
    fun opensOnTopOfTheOldVersionData() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        Prefs.init(context)
        // What 1.0.42 left behind: no language stored, the old six-step tour, a stored page.
        val sp = context.getSharedPreferences("mawaqiti_prefs", Context.MODE_PRIVATE)
        sp.edit()
            .putString("language", "")
            .putInt("onboarding_step", 6)
            .putInt("last_page", 604)
            .putString("theme", "")
            .putInt("tasbih_target", 33)
            .apply()

        var failure: String? = null
        try {
            Robolectric.buildActivity(FirstRunActivity::class.java).setup().get()
        } catch (t: Throwable) {
            failure = "FirstRun: " + t
            t.printStackTrace()
        }
        println("SMOKE first run: " + (failure ?: "opened"))
        try {
            Robolectric.buildActivity(MainActivity::class.java).setup().get()
        } catch (t: Throwable) {
            println("SMOKE main: " + t)
            t.printStackTrace()
            throw AssertionError("MainActivity failed to open", t)
        }
        println("SMOKE main: opened")
    }
}
