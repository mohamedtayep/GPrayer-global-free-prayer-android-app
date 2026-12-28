package com.gprayer.app

import android.content.Context
import android.os.Looper
import android.view.View
import android.widget.TextView
import androidx.test.core.app.ApplicationProvider
import com.gprayer.app.core.Prefs
import com.gprayer.app.ui.FirstRunActivity
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** الباگ المانع: زر ✓ في خطوة «طريقة الحساب» لازم يكمّل للمرحلة اللي بعدها. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33], qualifiers = "ar-rEG-w360dp-h780dp-xxhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class OnboardingTest {

    private val context: Context get() = ApplicationProvider.getApplicationContext()

    private fun launch(step: Int): FirstRunActivity {
        Prefs.init(context)
        Prefs.onboarded = false
        Prefs.firstRunDone = false
        Prefs.onboardingStep = step
        val a = Robolectric.buildActivity(FirstRunActivity::class.java).setup().get()
        val root = a.window.decorView
        root.measure(
            View.MeasureSpec.makeMeasureSpec(1080, View.MeasureSpec.EXACTLY),
            View.MeasureSpec.makeMeasureSpec(2340, View.MeasureSpec.EXACTLY)
        )
        root.layout(0, 0, 1080, 2340)
        shadowOf(Looper.getMainLooper()).idle()
        return a
    }

    @Test
    fun tickAdvancesFromTheMethodStep() {
        val a = launch(2)
        assertEquals("did not open on the method step", 2, a.stepForTest())
        val tick = a.nextViewForTest()
        println("ONBOARD tickText=" + (tick as TextView).text + " clickable=" + tick.isClickable +
            " enabled=" + tick.isEnabled + " visibility=" + tick.visibility)
        assertTrue("the tick is not clickable", tick.isClickable)
        tick.performClick()
        shadowOf(Looper.getMainLooper()).idle()
        println("ONBOARD step after tick=" + a.stepForTest())
        assertTrue("the tick did not move past the method step", a.stepForTest() > 2)
    }

    @Test
    fun everyStepAdvancesWithTheTick() {
        var step = 0
        while (step < 4) {
            val a = launch(step)
            a.tickForTest()
            shadowOf(Looper.getMainLooper()).idle()
            println("ONBOARD step $step -> " + a.stepForTest())
            assertTrue("step $step did not advance", a.stepForTest() > step)
            step++
        }
    }
}
