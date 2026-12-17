package com.gprayer.app

import android.app.Activity
import android.os.Looper
import android.view.View
import android.view.ViewGroup
import android.widget.ImageButton
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

/** Every screen needs its own way back, and back must not leave the app mid-navigation. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33], qualifiers = "ar-rEG-w411dp-h891dp-xxhdpi")
class BackNavigationTest {

    private fun hasBack(view: View, label: String): Boolean {
        if (view is ImageButton && view.contentDescription?.toString() == label) return true
        if (view is ViewGroup) for (i in 0 until view.childCount) {
            if (hasBack(view.getChildAt(i), label)) return true
        }
        return false
    }

    private fun check(activity: Class<out Activity>) {
        val controller = Robolectric.buildActivity(activity).setup()
        shadowOf(Looper.getMainLooper()).idle()
        val instance = controller.get()
        assertTrue("${activity.simpleName} has no back arrow", hasBack(instance.window.decorView, "رجوع"))
        (instance as androidx.appcompat.app.AppCompatActivity).onBackPressedDispatcher.onBackPressed()
        assertTrue("${activity.simpleName} did not close on back", instance.isFinishing)
    }

    private fun findBack(view: View, label: String): ImageButton? {
        if (view is ImageButton && view.contentDescription?.toString() == label) return view
        if (view is ViewGroup) for (i in 0 until view.childCount) {
            findBack(view.getChildAt(i), label)?.let { return it }
        }
        return null
    }

    /** The arrow drawn inside the screen, not the phone's back button. */
    @Test
    fun everyScreenGoesBackWithItsOwnArrow() {
        val screens = listOf(
            com.gprayer.app.ui.QuranActivity::class.java,
            com.gprayer.app.ui.LibraryActivity::class.java,
            com.gprayer.app.ui.SettingsActivity::class.java,
            com.gprayer.app.ui.MushafDownloadActivity::class.java,
            com.gprayer.app.ui.BookmarksActivity::class.java,
            com.gprayer.app.ui.QuranIndexActivity::class.java,
            com.gprayer.app.ui.NamesActivity::class.java,
            com.gprayer.app.ui.DuasActivity::class.java,
            com.gprayer.app.ui.ZakatActivity::class.java,
            com.gprayer.app.ui.HijriActivity::class.java,
            com.gprayer.app.ui.RateActivity::class.java
        )
        val problems = ArrayList<String>()
        for (screen in screens) {
            val controller = Robolectric.buildActivity(screen).setup()
            shadowOf(Looper.getMainLooper()).idle()
            val activity = controller.get()
            val arrow = findBack(activity.window.decorView, "رجوع")
            if (arrow == null) {
                problems.add(screen.simpleName + ": no arrow")
                continue
            }
            arrow.performClick()
            shadowOf(Looper.getMainLooper()).idle()
            if (!activity.isFinishing) problems.add(screen.simpleName + ": arrow did not close it")
        }
        assertTrue(problems.joinToString(" | "), problems.isEmpty())
    }

    @Test
    fun quranScreenCanGoBack() = check(com.gprayer.app.ui.QuranActivity::class.java)

    @Test
    fun libraryScreenCanGoBack() = check(com.gprayer.app.ui.LibraryActivity::class.java)

    @Test
    fun settingsScreenCanGoBack() = check(com.gprayer.app.ui.SettingsActivity::class.java)

    @Test
    fun downloadScreenCanGoBack() = check(com.gprayer.app.ui.MushafDownloadActivity::class.java)

    @Test
    fun bookmarksScreenCanGoBack() = check(com.gprayer.app.ui.BookmarksActivity::class.java)
}
