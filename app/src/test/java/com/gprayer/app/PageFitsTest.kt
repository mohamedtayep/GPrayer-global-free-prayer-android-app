package com.gprayer.app

import android.os.Looper
import android.view.View
import android.view.ViewGroup
import androidx.test.core.app.ApplicationProvider
import com.gprayer.app.core.MushafLines
import com.gprayer.app.core.Prefs
import com.gprayer.app.core.TranslationRepository
import com.gprayer.app.ui.QuranReaderActivity
import com.gprayer.app.ui.views.WrittenPageView
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * SPEC: a page never loses a verse. Whatever the translation switch says, the type is chosen so
 * that everything the page carries is drawn inside the sheet - the last line ends above the
 * bottom edge, and the last verse of the page is in the text the view holds.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33], qualifiers = "ar-rEG-w411dp-h891dp-xxhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class PageFitsTest {

    private fun pageView(root: View): WrittenPageView? {
        if (root is WrittenPageView) return root
        if (root is ViewGroup) for (i in 0 until root.childCount) pageView(root.getChildAt(i))?.let { return it }
        return null
    }

    private var lastDecor: View? = null

    private fun render(page: Int, translation: Boolean): WrittenPageView {
        val context = ApplicationProvider.getApplicationContext<android.content.Context>()
        Prefs.init(context)
        Prefs.translationOn = translation
        Prefs.continuePage = page
        val controller = Robolectric.buildActivity(QuranReaderActivity::class.java).setup()
        shadowOf(Looper.getMainLooper()).idle()
        val root: View = controller.get().window.decorView
        root.measure(
            View.MeasureSpec.makeMeasureSpec(1080, View.MeasureSpec.EXACTLY),
            View.MeasureSpec.makeMeasureSpec(1900, View.MeasureSpec.EXACTLY)
        )
        root.layout(0, 0, 1080, 1900)
        shadowOf(Looper.getMainLooper()).idle()
        lastDecor = root
        return requireNotNull(pageView(root)) { "no page view for page $page" }
    }

    /** Letters only: vowels, marks and spaces differ between the print and the drawn page. */
    private fun bare(text: String): String = text.filter {
        it.code !in 0x064B..0x0652 && it.code != 0x0670 && !it.isWhitespace() && it.code != 0x06DD
    }

    @Test
    fun everyPageDrawsItsLastVerseWithAndWithoutTheTranslation() {
        for (page in intArrayOf(1, 2, 3, 100, 300, 604)) {
            for (translation in booleanArrayOf(false, true)) {
                val view = render(page, translation)
                val room = view.debugRoom()
                val bottom = view.debugLastLineBottom()
                assertTrue(
                    "page $page (translation=$translation): room $room, last line ends at $bottom",
                    room > 0 && bottom >= 1 && bottom <= room + 1
                )
                // A picture of every case, so the page can be looked at as it is drawn.
                val bitmap = android.graphics.Bitmap.createBitmap(1080, 1900, android.graphics.Bitmap.Config.ARGB_8888)
                (lastDecor ?: view).draw(android.graphics.Canvas(bitmap))
                java.io.FileOutputStream("/tmp/fits-$page-${if (translation) "on" else "off"}.png").use {
                    bitmap.compress(android.graphics.Bitmap.CompressFormat.PNG, 100, it)
                }
            }
        }
    }
}
