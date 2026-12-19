package com.gprayer.app

import android.content.Context
import android.content.Intent
import android.os.Looper
import android.view.View
import android.view.ViewGroup
import android.widget.TextView
import androidx.test.core.app.ApplicationProvider
import com.gprayer.app.core.Prefs
import com.gprayer.app.ui.QuranReaderActivity
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * The page is the Quran. A phone set to another language used to lose the Arabic entirely and
 * show only the translation; this test fails if that ever comes back. It reads the page the way
 * the reader draws it - the views' own text after a real measure and layout - so it is not
 * guessing at the page builder's inputs.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33], qualifiers = "ar-rEG-w360dp-h633dp-xxhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class PageTextTest {

    private fun bare(text: String): String =
        text.replace(Regex("[\\u064B-\\u0652\\u0670\\u06DD\\u200F\\u2060\\u200E]"), "")

    private fun drawnPage(language: String, translation: Boolean): String {
        val context = ApplicationProvider.getApplicationContext<Context>()
        Prefs.init(context)
        Prefs.language = language
        Prefs.translationOn = translation
        Prefs.translationPrimary = false
        Prefs.quranContinuous = false
        val intent = Intent(context, QuranReaderActivity::class.java)
            .putExtra(QuranReaderActivity.EXTRA_PAGE, 2)
        val activity = Robolectric.buildActivity(QuranReaderActivity::class.java, intent).setup().get()
        shadowOf(Looper.getMainLooper()).idle()
        val root = activity.window.decorView
        root.measure(
            View.MeasureSpec.makeMeasureSpec(1080, View.MeasureSpec.EXACTLY),
            View.MeasureSpec.makeMeasureSpec(1900, View.MeasureSpec.EXACTLY)
        )
        root.layout(0, 0, 1080, 1900)
        shadowOf(Looper.getMainLooper()).idle()
        val out = StringBuilder()
        fun walk(view: View) {
            if (view is TextView) out.append(view.text).append('\n')
            if (view is ViewGroup) for (index in 0 until view.childCount) walk(view.getChildAt(index))
        }
        walk(root)
        return bare(out.toString())
    }

    @Test
    fun thePageKeepsItsArabicWhenTheInterfaceIsNotArabic() {
        val text = drawnPage(language = "en", translation = false)
        assertTrue("2:2 is not on the page: the Arabic verse was dropped", text.contains("ريب"))
        assertFalse("an English sentence is standing in for the verse", text.contains("This is the Book"))
    }

    @Test
    fun theTranslationSitsUnderTheArabicAndNeverReplacesIt() {
        val text = drawnPage(language = "ar", translation = true)
        assertTrue("the Arabic left when the translation was switched on", text.contains("ريب"))
        assertTrue("the translation did not appear", text.contains("This is the Book"))
    }
}
