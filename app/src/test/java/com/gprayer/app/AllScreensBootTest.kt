package com.gprayer.app

import android.app.Activity
import android.os.Looper
import org.junit.Assert.assertNotNull
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

/** Every activity in the app has to come up without throwing. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33], qualifiers = "ar-rEG-w411dp-h891dp-xxhdpi")
class AllScreensBootTest {

    private val screens = listOf(
        com.gprayer.app.ui.MainActivity::class.java,
        com.gprayer.app.ui.QuranActivity::class.java,
        com.gprayer.app.ui.QuranIndexActivity::class.java,
        com.gprayer.app.ui.QuranSearchActivity::class.java,
        com.gprayer.app.ui.QuranReaderActivity::class.java,
        com.gprayer.app.ui.LibraryActivity::class.java,
        com.gprayer.app.ui.HadithChapterActivity::class.java,
        com.gprayer.app.ui.HadithSearchActivity::class.java,
        com.gprayer.app.ui.AdhkarChapterActivity::class.java,
        com.gprayer.app.ui.SunnahActivity::class.java,
        com.gprayer.app.ui.NamesActivity::class.java,
        com.gprayer.app.ui.DuasActivity::class.java,
        com.gprayer.app.ui.TasbihActivity::class.java,
        com.gprayer.app.ui.BookmarksActivity::class.java,
        com.gprayer.app.ui.SettingsActivity::class.java,
        com.gprayer.app.ui.MushafDownloadActivity::class.java,
        com.gprayer.app.ui.RadioActivity::class.java,
        com.gprayer.app.ui.IqamaActivity::class.java,
        com.gprayer.app.ui.MonthActivity::class.java,
        com.gprayer.app.ui.HijriActivity::class.java,
        com.gprayer.app.ui.ZakatActivity::class.java,
        com.gprayer.app.ui.QiblaActivity::class.java,
        com.gprayer.app.ui.KhatmaActivity::class.java,
        com.gprayer.app.ui.ReadingLogActivity::class.java,
        com.gprayer.app.ui.AlarmsActivity::class.java,
        com.gprayer.app.ui.RateActivity::class.java,
        com.gprayer.app.ui.OnboardingActivity::class.java
    )

    @Test
    fun everyScreenStarts() {
        val failures = ArrayList<String>()
        for (screen in screens) {
            try {
                val controller = Robolectric.buildActivity(screen).setup()
                shadowOf(Looper.getMainLooper()).idle()
                assertNotNull(controller.get())
            } catch (e: Throwable) {
                failures.add(screen.simpleName + ": " + (e.cause ?: e).javaClass.simpleName + " " + ((e.cause ?: e).message ?: ""))
            }
        }
        if (failures.isNotEmpty()) {
            throw AssertionError("screens failed to start: " + failures.joinToString(" | "))
        }
    }
}
