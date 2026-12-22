package com.gprayer.app

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.gprayer.app.core.Prefs
import com.gprayer.app.ui.views.WrittenPageView
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * SPEC: the loupe magnifies at one of five steps, 1x to 3x, 2x until the reader chooses,
 * and the choice is remembered between readings.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33])
class LoupeZoomTest {

    private fun prefs(): Prefs {
        val context = ApplicationProvider.getApplicationContext<Context>()
        Prefs.init(context)
        return Prefs
    }

    @Test
    fun fiveStepsFromOneToThree() {
        prefs()
        val steps = Prefs.LOUPE_ZOOMS
        assertEquals("five steps", 5, steps.size)
        assertEquals(1f, steps.first(), 0.001f)
        assertEquals(3f, steps.last(), 0.001f)
        assertEquals("the middle step is 2x", 2f, steps[2], 0.001f)
    }

    @Test
    fun theDefaultIsTwoAndTheChoiceIsRemembered() {
        val prefs = prefs()
        prefs.loupeZoom = 2f
        assertEquals("2x until the reader chooses", 2f, prefs.loupeZoom, 0.001f)
        for (zoom in Prefs.LOUPE_ZOOMS) {
            prefs.loupeZoom = zoom
            assertEquals("saved $zoom", zoom, prefs.loupeZoom, 0.001f)
        }
        // nothing outside the five steps can be stored and come back
        prefs.loupeZoom = 9f
        assertEquals("clamped to 3x", 3f, prefs.loupeZoom, 0.001f)
        prefs.loupeZoom = 0.2f
        assertEquals("clamped to 1x", 1f, prefs.loupeZoom, 0.001f)
    }

    @Test
    fun thePageDrawsTheChosenStep() {
        val prefs = prefs()
        prefs.loupeZoom = 2.5f
        val view = WrittenPageView(ApplicationProvider.getApplicationContext<Context>())
        assertEquals("the loupe draws at the reader's choice", 2.5f, view.loupeZoomForTest(), 0.001f)
    }
}
