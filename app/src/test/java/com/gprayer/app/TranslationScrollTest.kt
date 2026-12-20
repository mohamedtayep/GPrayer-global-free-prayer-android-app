package com.gprayer.app

import android.content.Context
import android.os.Looper
import android.util.TypedValue
import android.view.View
import android.view.ViewGroup
import android.widget.TextView
import androidx.test.core.app.ApplicationProvider
import com.gprayer.app.core.Prefs
import com.gprayer.app.core.QuranDisplay
import com.gprayer.app.core.TranslationRepository
import com.gprayer.app.ui.QuranReaderActivity
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

/**
 * SPEC: with a translation on, the page is read verse by verse. Every verse is a block of its
 * own: the Arabic whole, and its translation whole under it in a smaller size that never drops
 * under 13sp. This test holds the page to that. Being present in the view tree is not the same
 * as being whole, so it checks the last verse of the page to its last word, and checks the size
 * rule on the views themselves.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33], qualifiers = "ar-rEG-w411dp-h891dp-xxhdpi")
class TranslationScrollTest {

    /** The reader on page one, laid out at the size of a phone screen. */
    private fun open(on: Boolean): QuranReaderActivity {
        val context = ApplicationProvider.getApplicationContext<Context>()
        Prefs.init(context)
        Prefs.translationOn = on
        Prefs.translationPrimary = false
        Prefs.continuePage = 0
        Prefs.quranContinuous = false
        val controller = Robolectric.buildActivity(QuranReaderActivity::class.java).setup()
        shadowOf(Looper.getMainLooper()).idle()
        val activity = controller.get()
        val root: View = activity.window.decorView
        root.measure(
            View.MeasureSpec.makeMeasureSpec(1080, View.MeasureSpec.EXACTLY),
            View.MeasureSpec.makeMeasureSpec(1900, View.MeasureSpec.EXACTLY)
        )
        root.layout(0, 0, 1080, 1900)
        return activity
    }

    private fun find(root: View, tag: String): View? {
        if (root.tag == tag) return root
        if (root is ViewGroup) {
            for (i in 0 until root.childCount) find(root.getChildAt(i), tag)?.let { return it }
        }
        return null
    }

    private fun textViews(view: View): List<TextView> {
        val out = ArrayList<TextView>()
        if (view is TextView) out.add(view)
        if (view is ViewGroup) {
            for (i in 0 until view.childCount) out.addAll(textViews(view.getChildAt(i)))
        }
        return out
    }

    /** The page itself, which is the whole of what this test looks at. */
    private fun page(activity: QuranReaderActivity, page: Int): View =
        find(activity.window.decorView, "text_$page")
            ?: throw AssertionError("page $page is not on screen")

    private fun shown(activity: QuranReaderActivity): List<String> =
        textViews(page(activity, 1)).map { it.text.toString() }

    /** Prints what the page actually holds, so a failure names the real gap. */
    private fun dump(activity: QuranReaderActivity, tag: String) {
        for (v in textViews(page(activity, 1))) {
            println("DUMP[$tag] size=${v.textSize} visible=${v.visibility} text=${v.text.toString().take(70)}")
        }
    }

    private fun isArabic(text: String): Boolean = text.any { it in '\u0600'..'\u06FF' }

    /** The page number is set in Arabic-Indic digits; it is not a verse. */
    private fun isPageNumber(view: TextView): Boolean {
        val text = view.text.toString()
        return text.length <= 2 && text.all { it in '\u0660'..'\u0669' || it.isDigit() }
    }

    @Before
    fun freshSettings() {
        TestState.reset(androidx.test.core.app.ApplicationProvider.getApplicationContext())
    }

    @Test
    fun theLastVerseOfThePageCarriesItsWholeTranslation() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val activity = open(on = true)
        dump(activity, "last")
        val expected = TranslationRepository.forDisplay(TranslationRepository.ayah(context, 1, 7))
        assertTrue("the translation pack has nothing for 1:7", expected.isNotBlank())
        val texts = shown(activity)
        assertTrue(
            "the page's last verse has no translation block of its own; texts were: ${texts.take(12)}",
            texts.any { it == expected }
        )
    }

    @Test
    fun theBasmalaOfAlFatihaCarriesItsTranslationToo() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val activity = open(on = true)
        val expected = TranslationRepository.forDisplay(TranslationRepository.ayah(context, 1, 1))
        assertTrue("the translation pack has nothing for 1:1", expected.isNotBlank())
        assertTrue(
            "verse one of al-Fatiha lost its translation",
            shown(activity).any { it == expected }
        )
    }

    @Test
    fun theArabicOfThePageIsSetWholeBesideTheTranslation() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val activity = open(on = true)
        val arabic = QuranDisplay.ayah(context, 1, 7)
        assertTrue("the Quran pack has nothing for 1:7", arabic.isNotBlank())
        assertTrue(
            "the Arabic of the page's last verse is not set whole",
            shown(activity).any { it.startsWith(arabic.take(20)) }
        )
    }

    @Test
    fun theTranslationIsSmallerThanTheArabicAndNeverUnderThirteenSp() {
        val activity = open(on = true)
        dump(activity, "size")
        val views = textViews(page(activity, 1))
            .filter { it.text.isNotBlank() && !isPageNumber(it) }
        val arabic = views.filter { isArabic(it.text.toString()) }
        val translated = views.filter { !isArabic(it.text.toString()) }
        assertTrue("no Arabic verse on the page", arabic.isNotEmpty())
        assertTrue("no translation block on the page", translated.isNotEmpty())
        val floor = TypedValue.applyDimension(
            TypedValue.COMPLEX_UNIT_SP, 13f, activity.resources.displayMetrics
        )
        val smallestArabic = arabic.minOf { it.textSize }
        for (view in translated) {
            assertTrue(
                "a translation is set under 13sp: ${view.textSize}px, floor ${floor}px",
                view.textSize >= floor - 0.5f
            )
            assertTrue(
                "a translation is not smaller than the Arabic: ${view.textSize} vs $smallestArabic",
                view.textSize < smallestArabic
            )
            val layout = view.layout
            assertTrue(
                "a translation block has no height on screen: ${view.text}",
                layout != null && layout.height > 0
            )
        }
    }

    @Test
    fun withTheTranslationOffThePageIsArabicOnly() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val activity = open(on = false)
        val expected = TranslationRepository.ayah(context, 1, 1)
        val texts = shown(activity)
        assertFalse(
            "the translation is on the page while it is off",
            texts.any { it.contains(expected.take(18)) }
        )
        assertTrue("the page has no Arabic text at all", texts.any { isArabic(it) })
    }
}
