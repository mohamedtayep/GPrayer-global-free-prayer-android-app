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

    /** The page on its own, laid out at the size the reader gives it. */
    private fun render(page: Int, translation: Boolean): WrittenPageView {
        val context = ApplicationProvider.getApplicationContext<android.content.Context>()
        Prefs.init(context)
        Prefs.translationOn = translation
        val view = WrittenPageView(context)
        view.setPage(context, page, com.gprayer.app.core.Palette.of(context))
        view.measure(
            View.MeasureSpec.makeMeasureSpec(1080, View.MeasureSpec.EXACTLY),
            View.MeasureSpec.makeMeasureSpec(1900, View.MeasureSpec.EXACTLY)
        )
        view.layout(0, 0, 1080, 1900)
        shadowOf(Looper.getMainLooper()).idle()
        // Drawing is what proves the page as it is seen; it also settles the text layout.
        val probe = android.graphics.Bitmap.createBitmap(1080, 1900, android.graphics.Bitmap.Config.ARGB_8888)
        view.draw(android.graphics.Canvas(probe))
        lastDecor = view
        return view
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
                // SPEC: with no translation the drawn page breaks exactly where the print does.
                if (!translation) {
                    val printed = requireNotNull(MushafLines.of(view.context, page))
                    // A printed line that carries no words draws no line, so the comparison is
                    // against the lines the print actually fills.
                    val filled = printed.count { it.kind == 'h' || it.kind == 'b' || it.segments.isNotEmpty() }
                    val drawnLines = view.debugLineCount()
                    assertTrue(
                        "page $page: print fills $filled lines, drew $drawnLines",
                        drawnLines == filled
                    )
                }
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
