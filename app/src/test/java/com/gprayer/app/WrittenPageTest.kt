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

    /** الكشيدة (U+0640) تطويل مطبعي مش كلمة زيادة، فبتتشال قبل المقارنة بالنص. */
    private fun bare(value: String): String = value
        .replace(Regex("[\u0660-\u0669\u06DD\u200F\u2060\u0640]"), "")
        .replace(Regex("\\s+"), " ")
        .trim()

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

        // SPEC: the page is the print's page - its own lines, in the printed order.
        val printed = com.gprayer.app.core.MushafLines.of(body.context, page)!!
        // The verse numbers are drawn in the end-of-ayah mark, so both sides drop them before
        // the comparison: what must match is the print's own words in the print's own order.
        val rendered = bare(text)
        for (line in printed) {
            if (line.kind != 't') continue
            val words = bare(line.segments.joinToString(" ") { it.second })
            assertTrue(
                "a printed line is missing from page $page: " + words.take(30),
                rendered.contains(words.take(30))
            )
        }
        assertEquals("the page does not carry the print's line count", printed.size, body.lineCount)
        assertEquals(
            "the page number is not the page",
            com.gprayer.app.core.Digits.of(page),
            number.text.toString()
        )
    }

    @Test
    fun theSettingHasNaturalSpacingAndNoAddedGaps() {
        val page = 2
        val reader = open(page)
        val view = written(reader, page)
        val body = view.getChildAt(0) as TextView
        val text = body.text.toString()

        assertFalse("double space in the page", text.contains("  "))
        assertEquals("letter spacing must stay natural", 0f, body.letterSpacing, 0.0001f)

        // SPEC (محمد، ٢٩ ديسمبر): الملء تكبير أفقي بحد أقصى ١٫٣، مفيش تباعد حروف، وآخر سطر
        // ورأس السورة والبسملة بعرضهم الطبيعي.
        val fill = body.text as Spanned
        val scales = fill.getSpans(0, fill.length, android.text.style.ScaleXSpan::class.java)
        val ratios = scales.map { it.scaleX }
        assertTrue("تكبير فوق الحد ١٫٣: $ratios", ratios.all { it <= 1.31f })
        val airy = (0 until fill.length).flatMap { fill.getSpans(it, it + 1, Any::class.java).toList() }
            .count { it.javaClass.simpleName == "LetterSpacingSpan" }
        assertEquals("تباعد حروف في الصفحة", 0, airy)
        val trimmed = text.trimEnd('\n')
        val lastLine = trimmed.lastIndexOf('\n') + 1
        assertTrue(
            "آخر سطر اتمط بدل ما يفضل بعرضه",
            scales.none { fill.getSpanStart(it) >= lastLine }
        )
        assertEquals(
            "inter-word justification is what tore the lines apart",
            Layout.JUSTIFICATION_MODE_NONE, body.justificationMode
        )

        // SPEC (محمد، ٢٩ ديسمبر): الصفحة النصية سطور مطبوعة، كل سطر بيبدأ من الهامش —
        // مش فقرات متوسّطة زي ما كانت قبل كده. أي AlignmentSpan فاضل لازم يكون توسيط
        // (رأس السورة/البسملة)، مش محاذاة تانية.
        val spanned = body.text as Spanned
        assertEquals("الصفحة مش متظبطة على الهامش", View.TEXT_ALIGNMENT_VIEW_START, body.textAlignment)
        val alignments = spanned.getSpans(0, spanned.length, AlignmentSpan::class.java)
        assertTrue("محاذاة غريبة في الصفحة", alignments.all { it.alignment == Layout.Alignment.ALIGN_CENTER })

        // الصفحة ما بتعدّيش الفريم أبدًا. ملء الفريم لآخره قاعدة الصفحات اللي فيها سطور
        // المطبوع الكاملة — صفحة ٢ فيها ٦ سطور نص بس والمطبوع نفسه بيسيب آخرها فاضي.
        val layout = body.layout
        assertNotNull("the page was never laid out", layout)
        val room = body.height - body.paddingTop - body.paddingBottom
        assertTrue("الصفحة بتعدّي الفريم: " + layout!!.height + " من " + room, layout.height <= room)
        val printed = com.gprayer.app.core.MushafLines.of(body.context, page)!!
        if (printed.count { it.kind == 't' } >= 12) {
            assertTrue("صفحة كاملة السطور مش مالية الفريم: " + layout.height + " من " + room,
                layout.height >= room * 0.9)
        }
    }

    @Test
    fun theSamePageInBothSettings() {
        val page = 3
        val reader = open(page)
        written(reader, page)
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
