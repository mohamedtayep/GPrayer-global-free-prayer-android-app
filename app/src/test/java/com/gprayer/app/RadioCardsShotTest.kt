package com.gprayer.app

import android.view.View
import android.view.ViewGroup
import androidx.test.core.app.ApplicationProvider
import com.gprayer.app.core.Prefs
import com.gprayer.app.core.RadioStations
import com.gprayer.app.ui.RadioActivity
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** SPEC: the radio is one screen of cards - every station on it, two to a row, with a play bar. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33], qualifiers = "ar-rEG-w411dp-h891dp-xxhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class RadioCardsShotTest {

    @Test
    fun everyStationIsACardOnOneScreen() {
        Prefs.init(ApplicationProvider.getApplicationContext())
        val activity = Robolectric.buildActivity(RadioActivity::class.java).setup().get()
        activity.runOnUiThread {}
        val root = activity.window.decorView
        val w = root.width.coerceAtLeast(1080)
        val h = root.height.coerceAtLeast(1900)
        activity.runOnUiThread {
            root.measure(
                View.MeasureSpec.makeMeasureSpec(w, View.MeasureSpec.EXACTLY),
                View.MeasureSpec.makeMeasureSpec(h, View.MeasureSpec.EXACTLY)
            )
            root.layout(0, 0, w, h)
        }
        val rows = allRows(root)
        assertTrue("the grid draws rows of cards", rows.isNotEmpty())
        assertEquals("two cards to a row", (RadioStations.all.size + 1) / 2, rows.size)
        val cells = rows.sumOf { it.childCount }
        val expected = RadioStations.all.size + (RadioStations.all.size % 2)
        assertEquals(expected, cells)

        shoot(root, w, h, "/tmp/radio-cards.png")

        // One station playing: its lamp is lit and only its card says so.
        com.gprayer.app.radio.RadioService.setPlayingForTest("quran_cairo")
        activity.runOnUiThread {
            activity.refreshForTest()
            root.measure(
                View.MeasureSpec.makeMeasureSpec(w, View.MeasureSpec.EXACTLY),
                View.MeasureSpec.makeMeasureSpec(h, View.MeasureSpec.EXACTLY)
            )
            root.layout(0, 0, w, h)
        }
        shoot(root, w, h, "/tmp/radio-playing.png")
        com.gprayer.app.radio.RadioService.setPlayingForTest(null)
    }

    private fun shoot(root: View, w: Int, h: Int, path: String) {
        val bitmap = android.graphics.Bitmap.createBitmap(w, h, android.graphics.Bitmap.Config.ARGB_8888)
        root.draw(android.graphics.Canvas(bitmap))
        java.io.FileOutputStream(path).use {
            bitmap.compress(android.graphics.Bitmap.CompressFormat.PNG, 100, it)
        }
        bitmap.recycle()
    }

    private fun allRows(view: View): List<ViewGroup> {
        val out = ArrayList<ViewGroup>()
        if (view is ViewGroup) {
            for (i in 0 until view.childCount) {
                val child = view.getChildAt(i)
                if (child is ViewGroup) {
                    val isGridRow = child.tag == "radio-row"
                    if (isGridRow) out.add(child) else out.addAll(allRows(child))
                }
            }
        }
        return out
    }
}
