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
import com.gprayer.app.core.Prefs
import com.gprayer.app.core.Symbols
import com.gprayer.app.ui.QuranReaderActivity
import org.junit.Assert.assertEquals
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
 * The verse sheet: the six actions at its foot, an icon over a name each, all six working.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33], qualifiers = "ar-rEG-w360dp-h740dp-xxhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class VerseSheetTest {

    private fun open(theme: AppTheme): QuranReaderActivity {
        val context = ApplicationProvider.getApplicationContext<android.content.Context>()
        Prefs.init(context)
        Prefs.language = "ar"
        Prefs.theme = theme
        val activity = Robolectric.buildActivity(QuranReaderActivity::class.java).setup().get()
        shadowOf(Looper.getMainLooper()).idle()
        activity.showAyah(2, 255)
        shadowOf(Looper.getMainLooper()).idle()
        lay(activity)
        return activity
    }

    private fun lay(activity: QuranReaderActivity) {
        val metrics = activity.resources.displayMetrics
        val root: View = activity.window.decorView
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

    /** The row of six actions: the last child of the sheet's panel. */
    private fun actionRow(activity: QuranReaderActivity): ViewGroup {
        val overlay = activity.window.decorView.findViewById<ViewGroup>(android.R.id.content)
            .let { findTagged(it, com.gprayer.app.ui.TafsirSheet.TAG) }
        assertNotNull("the verse sheet is open", overlay)
        val panel = (0 until overlay!!.childCount)
            .mapNotNull { overlay.getChildAt(it) as? LinearLayout }
            .first { it.orientation == LinearLayout.VERTICAL }
        val row = panel.getChildAt(panel.childCount - 1) as ViewGroup
        return row
    }

    private fun findTagged(root: View, tag: String): ViewGroup? {
        if (root is ViewGroup) {
            if (root.tag == tag) return root
            for (i in 0 until root.childCount) findTagged(root.getChildAt(i), tag)?.let { return it }
        }
        return null
    }

    @Test
    fun sixActionsWithAnIconAndANameEach() {
        val activity = open(AppTheme.WHITE)
        val row = actionRow(activity)
        assertEquals("six actions", 6, row.childCount)
        val expected = listOf(Symbols.HEADPHONES, Symbols.EDIT_NOTE, Symbols.BOOKMARK, Symbols.CONTENT_COPY, Symbols.SHARE, Symbols.CLOSE)
        for (i in 0 until row.childCount) {
            val cell = row.getChildAt(i) as LinearLayout
            assertEquals("action $i is an icon and a name", 2, cell.childCount)
            val icon = cell.getChildAt(0) as TextView
            val name = cell.getChildAt(1) as TextView
            assertEquals(
                "action $i icon is the approved glyph",
                String(Character.toChars(expected[i])), icon.text.toString()
            )
            assertEquals("action $i icon is gold", com.gprayer.app.core.Palette.of(activity).gold, icon.currentTextColor)
            assertTrue("action $i has a name", name.text.isNotEmpty())
            assertEquals("action $i is one line", 1, name.maxLines)
            assertTrue("action $i stays inside the row", cell.right <= row.width && cell.left >= 0)
            val layout = name.layout
            assertNotNull("action $i name is laid out", layout)
            for (line in 0 until layout.lineCount) {
                assertEquals("action $i name is cut", 0, layout.getEllipsisCount(line))
            }
        }
    }

    @Test
    fun theSheetIsDrawnInBothThemes() {
        for (night in booleanArrayOf(false, true)) {
            val activity = open(if (night) AppTheme.DARK else AppTheme.WHITE)
            val metrics = activity.resources.displayMetrics
            val bitmap = Bitmap.createBitmap(metrics.widthPixels, metrics.heightPixels, Bitmap.Config.ARGB_8888)
            val canvas = Canvas(bitmap)
            canvas.drawColor(if (night) 0xFF0E1512.toInt() else 0xFFF6F1E7.toInt())
            activity.window.decorView.draw(canvas)
            File("/tmp/verse").mkdirs()
            FileOutputStream("/tmp/verse/verse-sheet-" + (if (night) "night" else "day") + ".png").use {
                bitmap.compress(Bitmap.CompressFormat.PNG, 100, it)
            }
            bitmap.recycle()
            // the six actions are on screen in both
            assertEquals(6, actionRow(activity).childCount)
        }
    }
}
