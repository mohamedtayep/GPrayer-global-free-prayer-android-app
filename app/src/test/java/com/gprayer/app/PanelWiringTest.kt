package com.gprayer.app

import android.view.View
import androidx.test.core.app.ApplicationProvider
import com.gprayer.app.core.Prefs
import com.gprayer.app.ui.QuranReaderActivity
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** SPEC: the reading screen has no buttons; the tail opens the one panel and a cell opens its screen. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33], qualifiers = "ar-rEG-w411dp-h891dp-xxhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class PanelWiringTest {

    @Test
    fun tailOpensPanelAndCellOpensItsScreen() {
        Prefs.init(ApplicationProvider.getApplicationContext())
        val activity = Robolectric.buildActivity(QuranReaderActivity::class.java).setup().get()

        // the page keeps nothing above it
        assertEquals(View.GONE, activity.findViewById<View>(R.id.readerToolbar).visibility)
        assertEquals(View.GONE, activity.findViewById<View>(R.id.topDisplay).visibility)

        val panel = activity.panelView()
        assertNotNull("the panel is built with the screen", panel)
        assertEquals(View.GONE, panel!!.visibility)

        activity.findViewById<View>(R.id.chromeHandle).performClick()
        activity.runOnUiThread {}
        assertEquals("the tail opens the panel", View.VISIBLE, panel.visibility)
        assertTrue(activity.isPanelOpenForTest())

        // the screen as the reader sees it, panel open: lay the window out, settle the slide
        val root = activity.window.decorView
        val w = root.width.coerceAtLeast(1080)
        val h = root.height.coerceAtLeast(1900)
        val ex = View.MeasureSpec.makeMeasureSpec(w, View.MeasureSpec.EXACTLY)
        val ey = View.MeasureSpec.makeMeasureSpec(h, View.MeasureSpec.EXACTLY)
        activity.runOnUiThread {
            root.measure(ex, ey)
            root.layout(0, 0, w, h)
            panel.translationY = 0f
        }
        assertTrue("the open panel has a real height", panel.height > 0)
        val bitmap = android.graphics.Bitmap.createBitmap(w, h, android.graphics.Bitmap.Config.ARGB_8888)
        root.draw(android.graphics.Canvas(bitmap))
        java.io.FileOutputStream("/tmp/reader-panel-open.png").use {
            bitmap.compress(android.graphics.Bitmap.CompressFormat.PNG, 100, it)
        }
        bitmap.recycle()

        // the panel carries the approved ten cells, and each cell opens its own section
        val cells = activity.panelCellsForTest()
        assertEquals("ten cells in two rows of five", 10, cells.size)
        activity.runOnUiThread { cells[8].performClick() }
        activity.runOnUiThread {}
        assertEquals(com.gprayer.app.ui.ReaderSheet.TAB_HIFZ, activity.sheetTabForTest())
        activity.closeSheet()
        activity.runOnUiThread {}
        activity.runOnUiThread { cells[9].performClick() }
        activity.runOnUiThread {}
        assertEquals(com.gprayer.app.ui.ReaderSheet.TAB_KHATMA, activity.sheetTabForTest())
        activity.closeSheet()
        activity.runOnUiThread {}
        activity.openPanel()
        activity.runOnUiThread {}
        java.io.FileOutputStream("/tmp/panel-ten.png").use {
            bitmap2(root).compress(android.graphics.Bitmap.CompressFormat.PNG, 100, it)
        }

        activity.closePanel()
        activity.runOnUiThread {}
        assertTrue("closing puts it away", !activity.isPanelOpenForTest())
    }

    private fun bitmap2(root: View): android.graphics.Bitmap {
        val bmp = android.graphics.Bitmap.createBitmap(
            root.width.coerceAtLeast(1080), root.height.coerceAtLeast(1900),
            android.graphics.Bitmap.Config.ARGB_8888
        )
        root.draw(android.graphics.Canvas(bmp))
        return bmp
    }
}
