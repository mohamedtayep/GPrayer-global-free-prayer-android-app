package com.gprayer.app

import android.os.Looper
import android.view.View
import android.view.ViewGroup
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

/**
 * الشاشات الأربعة اللي بتحمل شريطها بنفسها: مساحة شريط النظام لازم تروح على الشريط نفسه،
 * مش على جذر المحتوى — وإلا بيبان فراغ ميت تحت الشريط.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33], qualifiers = "ar-rEG-w411dp-h891dp-xxhdpi")
class BottomNavInsetsTest {

    private val screens = listOf(
        com.gprayer.app.ui.MainActivity::class.java,
        com.gprayer.app.ui.QuranActivity::class.java,
        com.gprayer.app.ui.LibraryActivity::class.java,
        com.gprayer.app.ui.SettingsActivity::class.java
    )

    @Test
    fun systemBarSpaceGoesOnTheBarNotTheContent() {
        val failures = ArrayList<String>()
        for (screen in screens) {
            try {
                @Suppress("UNCHECKED_CAST")
                val controller = Robolectric.buildActivity(screen as Class<android.app.Activity>).setup()
                shadowOf(Looper.getMainLooper()).idle()
                val activity = controller.get()
                val content = activity.findViewById<ViewGroup>(android.R.id.content)
                val root = content.getChildAt(0)
                val tabs = activity.findViewById<View>(R.id.bottomTabs)
                assertNotNull("${screen.simpleName}: مفيش شريط سفلي", tabs)
                assertEquals(
                    "${screen.simpleName}: جذر المحتوى لازم من غير حشو سفلي",
                    0,
                    root.paddingBottom
                )
                // Robolectric مابيديش insets، فالمتوقع ارتفاع الشريط الأساسي ٦٤dp بالظبط
                val expected = (64 * activity.resources.displayMetrics.density).toInt()
                assertEquals(
                    "${screen.simpleName}: ارتفاع الشريط",
                    expected,
                    tabs!!.layoutParams.height
                )
                println("${screen.simpleName}: rootPadBottom=${root.paddingBottom} barHeight=${tabs.layoutParams.height} expected=$expected")
            } catch (t: Throwable) {
                failures.add("${screen.simpleName}: ${t.javaClass.simpleName}: ${t.message}")
            }
        }
        if (failures.isNotEmpty()) throw AssertionError(failures.joinToString("\n"))
    }
}
