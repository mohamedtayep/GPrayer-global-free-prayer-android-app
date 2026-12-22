package com.gprayer.app

import android.graphics.Bitmap
import android.graphics.Canvas
import android.os.Looper
import android.view.View
import android.view.ViewGroup
import android.widget.LinearLayout
import android.widget.TextView
import androidx.test.core.app.ApplicationProvider
import com.gprayer.app.core.AppTheme
import com.gprayer.app.core.Palette
import com.gprayer.app.core.Prefs
import com.gprayer.app.ui.QuranReaderActivity
import com.gprayer.app.ui.ReaderPanel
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
 * no subtitles, closed by the X in its header. No name may break inside a word, on any phone
 * width, in either theme, at the largest system font.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33], qualifiers = "ar-rEG-w411dp-h891dp-xxhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class PanelDesignTest {

    private fun prepare(theme: AppTheme = AppTheme.WHITE) {
        val context = ApplicationProvider.getApplicationContext<android.content.Context>()
        Prefs.init(context)
        Prefs.language = "ar"
        Prefs.theme = theme
    }

    private fun lay(activity: QuranReaderActivity) {
        val metrics = activity.resources.displayMetrics
        val root: View = activity.window.decorView
        // a pass may change a name's size and ask for another: end on a layout, not on an idle
        for (pass in 0 until 3) {
            root.measure(
                View.MeasureSpec.makeMeasureSpec(metrics.widthPixels, View.MeasureSpec.EXACTLY),
                View.MeasureSpec.makeMeasureSpec(metrics.heightPixels, View.MeasureSpec.EXACTLY)
            )
            root.layout(0, 0, metrics.widthPixels, metrics.heightPixels)
            shadowOf(Looper.getMainLooper()).idle()
        }
        root.measure(
            View.MeasureSpec.makeMeasureSpec(metrics.widthPixels, View.MeasureSpec.EXACTLY),
            View.MeasureSpec.makeMeasureSpec(metrics.heightPixels, View.MeasureSpec.EXACTLY)
        )
        root.layout(0, 0, metrics.widthPixels, metrics.heightPixels)
    }

    private fun openReader(theme: AppTheme): QuranReaderActivity {
        prepare(theme)
        val activity = Robolectric.buildActivity(QuranReaderActivity::class.java).setup().get()
        shadowOf(Looper.getMainLooper()).idle()
        activity.openPanel()
        shadowOf(Looper.getMainLooper()).idle()
        lay(activity)
        return activity
    }

    private fun rows(panel: View): List<ViewGroup> =
        (0 until (panel as ViewGroup).childCount)
            .mapNotNull { panel.getChildAt(it) as? ViewGroup }
            .filter { it.tag == "cells" }

    private fun names(panel: View): List<TextView> = rows(panel).flatMap { row ->
        (0 until row.childCount).map { (row.getChildAt(it) as ViewGroup).getChildAt(1) as TextView }
    }

    private fun checkNames(panel: View, tag: String) {
        val rows = rows(panel)
        assertEquals("$tag: two rows", 2, rows.size)
        for (row in rows) {
            assertEquals("$tag: five doors in a row", 5, row.childCount)
            for (i in 0 until row.childCount) {
                val cell = row.getChildAt(i) as ViewGroup
                val name = cell.getChildAt(1) as TextView
                assertTrue("$tag: door $i is inside the row", cell.right <= row.width && cell.left >= 0)
                val layout = name.layout
                assertNotNull(
                    "$tag: door $i has no text layout (cell ${cell.width}px, name ${name.width}px)",
                    layout
                )
                for (line in 0 until layout.lineCount) {
                    assertEquals("$tag: door $i name is cut", 0, layout.getEllipsisCount(line))
                }
                // a line may only end where the text has a space: never inside a word
                val text = name.text.toString()
                for (line in 0 until layout.lineCount - 1) {
                    val end = layout.getLineEnd(line)
                    if (end <= 0 || end >= text.length) continue
                    assertTrue(
                        "$tag: '${name.text}' breaks inside a word",
                        text[end - 1] == ' ' || text[end] == ' '
                    )
                }
            }
        }
    }

    private fun shot(activity: QuranReaderActivity, name: String, night: Boolean) {
        val metrics = activity.resources.displayMetrics
        val bitmap = Bitmap.createBitmap(metrics.widthPixels, metrics.heightPixels, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bitmap)
        canvas.drawColor(if (night) 0xFF0E1512.toInt() else 0xFFF6F1E7.toInt())
        activity.window.decorView.draw(canvas)
        File("/tmp/panel3").mkdirs()
        FileOutputStream("/tmp/panel3/$name.png").use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
        bitmap.recycle()
    }

    /** Opens the panel, checks every name, and draws it. */
    private fun checkAndShot(theme: AppTheme, tag: String, bigFont: Boolean = false) {
        val activity = openReader(theme)
        val panel = activity.panelView()!!
        if (bigFont) {
            // the largest system font doubles every name (13sp -> 26sp)
            for (name in names(panel)) name.setTextSize(android.util.TypedValue.COMPLEX_UNIT_SP, 26f)
            ReaderPanel(activity, Palette.of(activity), {}, {}).fitNames(panel)
            lay(activity)
        }
        checkNames(panel, tag)
        shot(activity, tag.replace(' ', '-'), theme == AppTheme.DARK)
    }

    @Test
    fun thePanelHoldsTenDoorsAndItsXClosesIt() {
        val activity = openReader(AppTheme.WHITE)
        val cells = activity.panelCellsForTest()
        assertEquals("ten doors", 10, cells.size)
        for (cell in cells) {
            val box = cell as LinearLayout
            assertEquals("a door is an icon and a name, nothing else", 2, box.childCount)
            val icon = box.getChildAt(0) as TextView
            val name = box.getChildAt(1) as TextView
            assertEquals(
                "icon is drawn at 24sp",
                24f, icon.textSize / activity.resources.displayMetrics.scaledDensity, 0.6f
            )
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
        checkNames(activity.panelView()!!, "411dp day")
        shot(activity, "panel-411-day", false)
    }

    @Test
    @Config(qualifiers = "ar-rEG-w320dp-h640dp-xxhdpi")
    fun narrowPhone() {
        checkAndShot(AppTheme.WHITE, "panel-320-day")
        checkAndShot(AppTheme.DARK, "panel-320-night")
        checkAndShot(AppTheme.WHITE, "panel-320-bigfont", bigFont = true)
    }

    @Test
    @Config(qualifiers = "ar-rEG-w360dp-h740dp-xxhdpi")
    fun ordinaryPhone() {
        checkAndShot(AppTheme.WHITE, "panel-360-day")
        checkAndShot(AppTheme.DARK, "panel-360-night", bigFont = true)
    }
}
