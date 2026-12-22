package com.gprayer.app

import android.app.Activity
import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.os.Looper
import android.view.View
import android.view.ViewGroup
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.TextView
import androidx.test.core.app.ApplicationProvider
import com.gprayer.app.core.AppTheme
import com.gprayer.app.core.Palette
import com.gprayer.app.core.Prefs
import com.gprayer.app.ui.QuranReaderActivity
import com.gprayer.app.ui.ReaderPanel
import com.gprayer.app.ui.views.WrittenPageView
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File
import java.io.FileOutputStream

/**
 * The one panel of the reading screen: ten doors in two rows of five, an icon and a name each,
 * no subtitles, closed by the X in its header.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33], qualifiers = "ar-rEG-w411dp-h891dp-xxhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class PanelDesignTest {

    private fun prepare() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        Prefs.init(context)
        Prefs.language = "ar"
        Prefs.theme = AppTheme.WHITE
    }

    private fun shot(root: View, width: Int, height: Int, name: String, night: Boolean) {
        root.measure(
            View.MeasureSpec.makeMeasureSpec(width, View.MeasureSpec.EXACTLY),
            View.MeasureSpec.makeMeasureSpec(height, View.MeasureSpec.EXACTLY)
        )
        root.layout(0, 0, width, height)
        shadowOf(Looper.getMainLooper()).idle()
        val bitmap = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bitmap)
        canvas.drawColor(if (night) 0xFF0E1512.toInt() else 0xFFF6F1E7.toInt())
        root.draw(canvas)
        File("/tmp/panel2").mkdirs()
        FileOutputStream("/tmp/panel2/$name.png").use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
        bitmap.recycle()
    }

    @Test
    fun thePanelHoldsTenDoorsAndItsXClosesIt() {
        prepare()
        val activity = Robolectric.buildActivity(QuranReaderActivity::class.java).setup().get()
        shadowOf(Looper.getMainLooper()).idle()
        activity.openPanel()
        shadowOf(Looper.getMainLooper()).idle()

        val cells = activity.panelCellsForTest()
        assertEquals("ten doors", 10, cells.size)
        for (cell in cells) {
            val box = cell as LinearLayout
            assertEquals("a door is an icon and a name, nothing else", 2, box.childCount)
            val icon = box.getChildAt(0) as TextView
            val name = box.getChildAt(1) as TextView
            assertEquals("icon is drawn at 24sp", 24f, icon.textSize / activity.resources.displayMetrics.scaledDensity, 0.6f)
            assertEquals("icon is gold", Palette.of(activity).gold, icon.currentTextColor)
            assertTrue("name is written", name.text.isNotEmpty())
            assertTrue("name never runs past two lines", name.maxLines <= 2)
        }

        val close = activity.panelCloseForTest()
        assertNotNull("the header carries an X", close)
        assertTrue("the panel is open", activity.isPanelOpenForTest())
        activity.runOnUiThread { close!!.performClick() }
        shadowOf(Looper.getMainLooper()).idle()
        assertFalse("the X closes the panel", activity.isPanelOpenForTest())
    }

    @Test
    fun thePanelIsOpaqueOverThePage() {
        prepare()
        val context = ApplicationProvider.getApplicationContext<Context>()
        for (night in booleanArrayOf(true, false)) {
            val palette = Palette.of(context, night)
            val root = FrameLayout(context)
            val page = WrittenPageView(context)
            page.setPage(context, 2, palette)
            root.addView(page, FrameLayout.LayoutParams(1080, 1900))
            val panel = ReaderPanel(context, palette, {}, {})
            val view = panel.build()
            root.addView(
                view,
                FrameLayout.LayoutParams(1080, FrameLayout.LayoutParams.WRAP_CONTENT, android.view.Gravity.BOTTOM)
            )
            // the sheet is solid: the page never shows through it
            val bg = view.background as android.graphics.drawable.GradientDrawable
            @Suppress("DEPRECATION")
            val fill = bg.color?.defaultColor ?: 0
            val alpha = android.graphics.Color.alpha(fill)
            assertEquals("panel background is opaque", 255, alpha)
            shot(root, 1080, 1900, if (night) "panel-night" else "panel-day", night)
        }
        // and again on a narrow phone, where the five names have the least room
        val palette = Palette.of(context, false)
        val narrow = FrameLayout(context)
        val page = WrittenPageView(context)
        page.setPage(context, 2, palette)
        narrow.addView(page, FrameLayout.LayoutParams(960, 1700))
        narrow.addView(
            ReaderPanel(context, palette, {}, {}).build(),
            FrameLayout.LayoutParams(960, FrameLayout.LayoutParams.WRAP_CONTENT, android.view.Gravity.BOTTOM)
        )
        shot(narrow, 960, 1700, "panel-320", false)
        val rows = (0 until (narrow.getChildAt(1) as ViewGroup).childCount)
            .map { (narrow.getChildAt(1) as ViewGroup).getChildAt(it) as? ViewGroup }
            .filter { it?.tag == "cells" }
        assertEquals("two rows", 2, rows.size)
        for (row in rows) {
            assertEquals("five doors in a row", 5, row!!.childCount)
            for (i in 0 until row.childCount) {
                val cell = row.getChildAt(i) as ViewGroup
                val name = cell.getChildAt(1) as TextView
                assertTrue("door $i is inside the row", cell.right <= row.width && cell.left >= 0)
                val layout = name.layout
                assertNotNull("door $i has a laid out name", layout)
                for (line in 0 until layout.lineCount) {
                    assertEquals("door $i name is cut", 0, layout.getEllipsisCount(line))
                }
            }
        }
    }
}
