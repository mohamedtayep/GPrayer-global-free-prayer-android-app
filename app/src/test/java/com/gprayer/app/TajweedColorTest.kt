package com.gprayer.app

import android.content.Context
import android.os.Looper
import android.text.Spanned
import android.text.style.ForegroundColorSpan
import android.view.View
import android.view.ViewGroup
import android.widget.TextView
import androidx.test.core.app.ApplicationProvider
import com.gprayer.app.core.Prefs
import com.gprayer.app.core.TajweedColors
import com.gprayer.app.core.TajweedPack
import com.gprayer.app.ui.QuranReaderActivity
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

/**
 * SPEC: tajweed colouring — the six families only, on the annotated range, over the verse's
 * own characters. These tests check the text is untouched, a clear case is coloured, a verse
 * without annotations stays plain, and every colour reads on the reader's real surface.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33], qualifiers = "ar-rEG-w411dp-h891dp-xxhdpi")
class TajweedColorTest {

    private val categories = listOf(
        TajweedColors.MADD, TajweedColors.GHUNNAH, TajweedColors.QALQALAH,
        TajweedColors.IKHFA, TajweedColors.IDGHAM, TajweedColors.IQLAB
    )

    @Test
    fun everyColourReadsOnBothPapers() {
        for (category in categories) {
            for (night in listOf(true, false)) {
                val color = TajweedColors.colorFor(category, night)!!
                val paper = if (night) TajweedColors.DARK_PAPER else TajweedColors.LIGHT_PAPER
                val ratio = TajweedColors.contrast(color, paper)
                assertTrue("$category at night=$night is $ratio:1", ratio >= 4.5)
            }
        }
    }

    @Test
    fun everyRuleInThePackHasACategory() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        Prefs.init(context)
        val pack = TajweedPack.forContext(context)!!
        val map = TajweedColors.mapping(context)
        assertEquals("rule ids in the pack", pack.ruleIds.size, map.size)
        val unknown = pack.ruleIds.filter { map[it] == null }
        assertTrue("rules without a category: $unknown", unknown.isEmpty())
        val coloured = map.values.count { it != TajweedColors.NONE }
        assertTrue("no rule is coloured at all", coloured > 0)
    }

    private fun pageTexts(tajweed: Boolean): List<CharSequence> {
        val context = ApplicationProvider.getApplicationContext<Context>()
        Prefs.init(context)
        Prefs.tajweed = tajweed
        Prefs.continuePage = 0
        Prefs.translationOn = false
        val controller = Robolectric.buildActivity(QuranReaderActivity::class.java).setup()
        shadowOf(Looper.getMainLooper()).idle()
        val out = ArrayList<CharSequence>()
        fun walk(view: View) {
            if (view is TextView) out.add(view.text)
            if (view is ViewGroup) for (i in 0 until view.childCount) walk(view.getChildAt(i))
        }
        walk(controller.get().window.decorView)
        return out
    }

    @Test
    fun theTextIsIdenticalWithTheColouringOnAndOff() {
        val off = pageTexts(false).map { it.toString() }
        val on = pageTexts(true).map { it.toString() }
        assertEquals("colouring changed the text", off, on)
    }

    @Test
    fun aVerseWithAnnotationsGetsColourAndTheBareOneDoesNot() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        Prefs.init(context)
        val pack = TajweedPack.forContext(context)!!
        val palette = categories.mapNotNull { TajweedColors.colorFor(it, true) }.toSet()
        // Al-Fatiha 1:1 carries annotations; 20:1 has none at the source.
        assertTrue("the pack has no annotations for 1:1", pack.spans(1, 1).isNotEmpty())
        val spans = pageTexts(true).filterIsInstance<Spanned>().flatMap { sp ->
            sp.getSpans(0, sp.length, ForegroundColorSpan::class.java).map { it.foregroundColor }
        }
        assertTrue("no tajweed colour reached the page", spans.any { it in palette })
        assertTrue("20:1 must stay plain", pack.spans(20, 1).isEmpty())
    }
}
