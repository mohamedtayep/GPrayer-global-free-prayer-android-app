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
