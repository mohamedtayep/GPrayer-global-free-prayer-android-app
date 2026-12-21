package com.gprayer.app

import android.content.Context
import android.os.Looper
import android.view.View
import android.view.ViewGroup
import android.widget.TextView
import androidx.test.core.app.ApplicationProvider
import com.gprayer.app.core.Prefs
import com.gprayer.app.ui.QuranReaderActivity
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * SPEC: the large reading mode as the reader sees it - every verse once, carrying its number,
 * with a way back to the page on the screen.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33], qualifiers = "ar-rEG-w411dp-h891dp-xxhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class LargeReadingShotTest {

    private fun reader(): QuranReaderActivity {
        val context = ApplicationProvider.getApplicationContext<Context>()
        Prefs.init(context)
        Prefs.quranLargeReading = true
        Prefs.quranContinuous = false
        Prefs.quranLargeSize = 26
        val intent = android.content.Intent(context, QuranReaderActivity::class.java)
            .putExtra(QuranReaderActivity.EXTRA_SURAH, 1)
            .putExtra(QuranReaderActivity.EXTRA_AYAH, 1)
            .putExtra(QuranReaderActivity.EXTRA_PAGE, 1)
        val activity = Robolectric.buildActivity(QuranReaderActivity::class.java, intent).setup().get()
        shadowOf(Looper.getMainLooper()).idle()
        val root = activity.window.decorView
        root.measure(
            View.MeasureSpec.makeMeasureSpec(1080, View.MeasureSpec.EXACTLY),
            View.MeasureSpec.makeMeasureSpec(1900, View.MeasureSpec.EXACTLY)
        )
        root.layout(0, 0, 1080, 1900)
        shadowOf(Looper.getMainLooper()).idle()
        return activity
    }

    private fun all(view: View): List<View> {
        val out = ArrayList<View>()
        out.add(view)
        if (view is ViewGroup) for (i in 0 until view.childCount) out.addAll(all(view.getChildAt(i)))
        return out
    }

    @Test
    fun theVerseAppearsOnceWithItsNumberAndTheModeCanBeLeft() {
        val activity = reader()
        val root = activity.window.decorView
        val verses = all(root).filterIsInstance<TextView>()
            .filter { it.textSize > 60f && it.text.isNotBlank() }
        println("verse views: ${verses.size} -> ${verses.take(3).map { it.text.take(24).toString() }}")
        assertTrue("the surah's verses are on the screen", verses.size >= 7)
        // once each: no two verse views carry the same text
        val bodies = verses.map { it.text.toString().replace("\u06DD", "").trim() }
        assertEquals("every verse is drawn once", bodies.size, bodies.toSet().size)
        assertTrue("the verse carries its number", verses.first().text.contains("\u06DD"))

        // one large-reading sheet only
        val scrolls = all(root).filterIsInstance<android.widget.ScrollView>()
        println("scroll views: ${scrolls.size}")
        assertEquals("one sheet, not two", 1, scrolls.count { it.visibility == View.VISIBLE })

        val shot = android.graphics.Bitmap.createBitmap(1080, 1900, android.graphics.Bitmap.Config.ARGB_8888)
        val canvas = android.graphics.Canvas(shot)
        canvas.drawColor(com.gprayer.app.core.Palette.of(activity).bg)
        root.draw(canvas)
        java.io.FileOutputStream("/tmp/large-reading.png").use {
            shot.compress(android.graphics.Bitmap.CompressFormat.PNG, 100, it)
        }
        shot.recycle()

        // the way out is on the screen, and it works
        val close = all(root).filterIsInstance<TextView>().firstOrNull { it.text?.toString() == "إغلاق" }
        assertTrue("the mode carries a way out", close != null)
        close!!.performClick()
        shadowOf(Looper.getMainLooper()).idle()
        assertTrue("leaving the mode returns to the page", !Prefs.quranLargeReading)
        assertEquals("the mushaf page is back", View.VISIBLE, activity.findViewById<View>(R.id.pagePager).visibility)
    }
}
