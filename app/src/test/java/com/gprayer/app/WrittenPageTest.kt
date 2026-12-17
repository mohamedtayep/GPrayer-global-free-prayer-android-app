package com.gprayer.app

import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Canvas
import android.os.Looper
import android.text.Layout
import android.text.Spanned
import android.text.style.AlignmentSpan
import android.view.View
import android.view.ViewGroup
import android.widget.TextView
import androidx.test.core.app.ApplicationProvider
import com.gprayer.app.core.Prefs
import com.gprayer.app.core.QuranDisplay
import com.gprayer.app.core.QuranPages
import com.gprayer.app.ui.QuranReaderActivity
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
import java.io.FileOutputStream

/**
 * The written page: the same 604 pages as the artwork, the same verses on each page,
 * the surah band where a surah starts and the page number below.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33], qualifiers = "ar-rEG-w411dp-h891dp-xxhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class WrittenPageTest {

    private fun shot(root: View, name: String) {
        root.measure(
            View.MeasureSpec.makeMeasureSpec(1080, View.MeasureSpec.EXACTLY),
            View.MeasureSpec.makeMeasureSpec(1900, View.MeasureSpec.EXACTLY)
        )
        root.layout(0, 0, 1080, 1900)
        val bitmap = Bitmap.createBitmap(1080, 1900, Bitmap.Config.ARGB_8888)
        root.draw(Canvas(bitmap))
        FileOutputStream("/tmp/shot-$name.png").use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
    }

    private fun tagged(root: View, prefix: String): View? {
        if (root.tag is String && (root.tag as String).startsWith(prefix)) return root
        if (root is ViewGroup) {
            for (i in 0 until root.childCount) {
                val found = tagged(root.getChildAt(i), prefix)
                if (found != null) return found
            }
        }
        return null
    }

    private fun open(page: Int): QuranReaderActivity {
        val context = ApplicationProvider.getApplicationContext<Context>()
        Prefs.init(context)
        Prefs.mushafImages = false
        val intent = Intent(context, QuranReaderActivity::class.java)
            .putExtra(QuranReaderActivity.EXTRA_PAGE, page)
        val controller = Robolectric.buildActivity(QuranReaderActivity::class.java, intent).setup()
        shadowOf(Looper.getMainLooper()).idle()
        return controller.get()
    }

    private fun written(reader: QuranReaderActivity, page: Int): ViewGroup {
        shot(reader.window.decorView, "probe")
        val view = tagged(reader.window.decorView, "text_$page")
        assertNotNull("no written page $page on screen", view)
        return view as ViewGroup
    }

    @Test
    fun thePageHoldsExactlyItsOwnVerses() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val page = 2
        val reader = open(page)
        val view = written(reader, page)
        val body = view.getChildAt(0) as TextView
        val number = view.getChildAt(1) as TextView
        val text = body.text.toString()

        val range = QuranPages.rangeOf(context, page)!!
        val firstVerse = QuranDisplay.stripBasmala(
            context, range.first.first, range.first.second,
            QuranDisplay.surah(context, range.first.first)[range.first.second - 1]
        )
        val lastVerse = QuranDisplay.stripBasmala(
            context, range.second.first, range.second.second,
            QuranDisplay.surah(context, range.second.first)[range.second.second - 1]
        )
        assertTrue("first verse of page $page is missing", text.contains(firstVerse))
        assertTrue("last verse of page $page is missing", text.contains(lastVerse))
        assertEquals("the page number is not the page", page.toString(), number.text.toString())
        assertTrue("no surah band on the page a surah starts on", text.contains("سُورَةُ"))
    }

    @Test
    fun theSettingHasNaturalSpacingAndNoAddedGaps() {
        val page = 2
        val reader = open(page)
        val view = written(reader, page)
        val body = view.getChildAt(0) as TextView
        val text = body.text.toString()

        assertFalse("double space in the page", text.contains("  "))
        assertFalse("a space was added before the end-of-ayah mark", text.contains(" \u2060"))
        assertTrue("the end-of-ayah mark is not glued to the verse", text.contains("\u2060\u200F\u06DD"))
        assertEquals("letter spacing must stay natural", 0f, body.letterSpacing, 0.0001f)
        assertEquals("inter-word justification is what tore the lines apart",
            Layout.JUSTIFICATION_MODE_NONE, body.justificationMode)

        val spanned = body.text as Spanned
        val alignments = spanned.getSpans(0, spanned.length, AlignmentSpan::class.java)
        assertTrue("the page is not set centred", alignments.isNotEmpty())
        assertTrue("a paragraph is not centred",
            alignments.all { it.alignment == Layout.Alignment.ALIGN_CENTER })
    }

    @Test
    fun theSamePageInBothSettings() {
        val page = 3
        val reader = open(page)
        written(reader, page)
        reader.setChrome(true)
        shadowOf(Looper.getMainLooper()).idle()

        val mode = reader.findViewById<TextView>(R.id.readerMode)
        mode.performClick()
        shadowOf(Looper.getMainLooper()).idle()

        assertEquals("the switch did not change the setting", true, Prefs.mushafImages)
        shot(reader.window.decorView, "probe-artwork")
        assertNotNull("the artwork did not open on the same page", tagged(reader.window.decorView, "page_$page"))
    }

    @Test
    fun thePageOnTheLightTheme() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        Prefs.init(context)
        Prefs.theme = com.gprayer.app.core.AppTheme.WHITE
        val reader = open(2)
        written(reader, 2)
        shot(reader.window.decorView, "written-2-light")
        Prefs.theme = com.gprayer.app.core.AppTheme.DARK
    }

    @Test
    fun pagesOfDifferentLengths() {
        // Al-Fatiha, a page of Al-Baqara, and the page of the short surahs at the end.
        for (page in intArrayOf(1, 2, 601)) {
            val reader = open(page)
            written(reader, page)
            shot(reader.window.decorView, "written-$page")
        }
    }
}
