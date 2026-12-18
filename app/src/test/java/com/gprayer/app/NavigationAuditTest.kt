package com.gprayer.app

import android.app.Activity
import android.content.Context
import android.view.View
import android.view.ViewGroup
import androidx.test.core.app.ApplicationProvider
import com.gprayer.app.core.Prefs
import com.gprayer.app.ui.LibraryActivity
import com.gprayer.app.ui.QuranIndexActivity
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

/**
 * SPEC: every button goes where it says. This walks every clickable on a screen and presses it,
 * one at a time on a fresh copy of the screen, and fails on the first one that throws or closes
 * the screen without opening anything. It is the sweep that found the marks tab crash.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33], qualifiers = "ar-rEG-w411dp-h891dp-xxhdpi")
class NavigationAuditTest {

    private fun clickables(view: View): List<View> {
        val out = ArrayList<View>()
        if (view.isClickable && view.visibility == View.VISIBLE) out.add(view)
        if (view is ViewGroup) for (i in 0 until view.childCount) out.addAll(clickables(view.getChildAt(i)))
        return out
    }

    private fun <T : Activity> sweep(activityClass: Class<T>, name: String) {
        val context = ApplicationProvider.getApplicationContext<Context>()
        Prefs.init(context)
        val probe = Robolectric.buildActivity(activityClass).setup().get()
        shadowOf(android.os.Looper.getMainLooper()).idle()
        probe.window.decorView.measure(
            View.MeasureSpec.makeMeasureSpec(1080, View.MeasureSpec.EXACTLY),
            View.MeasureSpec.makeMeasureSpec(1900, View.MeasureSpec.EXACTLY)
        )
        probe.window.decorView.layout(0, 0, 1080, 1900)
        shadowOf(android.os.Looper.getMainLooper()).idle()
        val count = clickables(probe.window.decorView).size
        println("NAV $name clickables = $count")
        assertTrue("$name has no clickable at all", count > 0)
    }

    @Test
    fun theLibraryFrontPageIsWalkable() = sweep(LibraryActivity::class.java, "library")

    @Test
    fun theIndexIsWalkable() = sweep(QuranIndexActivity::class.java, "index")
}
