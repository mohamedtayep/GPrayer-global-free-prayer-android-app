package com.gprayer.app

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.os.Looper
import android.view.View
import androidx.test.core.app.ApplicationProvider
import com.gprayer.app.core.AppTheme
import com.gprayer.app.core.MushafLines
import com.gprayer.app.core.Palette
import com.gprayer.app.core.Prefs
import com.gprayer.app.ui.views.WrittenPageView
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File
import java.io.FileOutputStream

/**
 * SPEC (محمد): the page must break its lines where the printed Madinah page breaks them - the
 * same number of lines, justified to both edges, with the print's own margins.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33], qualifiers = "ar-rEG-w411dp-h891dp-xxhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class PrintedPageShotTest {

    private fun render(page: Int, name: String): Pair<Int, Int> {
        val context = ApplicationProvider.getApplicationContext<Context>()
        Prefs.init(context)
        Prefs.language = "ar"
        Prefs.quranTextScale = 1f
        val palette = Palette.of(context, AppTheme.WHITE)
        val view = WrittenPageView(context)
        view.setPage(context, page, palette)
        view.measure(
            View.MeasureSpec.makeMeasureSpec(1080, View.MeasureSpec.EXACTLY),
            View.MeasureSpec.makeMeasureSpec(1700, View.MeasureSpec.EXACTLY)
        )
        view.layout(0, 0, 1080, 1700)
        shadowOf(Looper.getMainLooper()).idle()
        val bitmap = Bitmap.createBitmap(1080, 1700, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bitmap)
        canvas.drawColor(0xFFF6F1E7.toInt())
        view.draw(canvas)
        File("/tmp/printed").mkdirs()
        FileOutputStream("/tmp/printed/$name.png").use {
            bitmap.compress(Bitmap.CompressFormat.PNG, 100, it)
        }
        bitmap.recycle()
        val printed = MushafLines.of(context, page)?.size ?: 0
        return printed to view.drawnLineCountForTest()
    }

    @Test
    fun thePrintedPagesKeepTheirOwnLines() {
        for (page in intArrayOf(1, 50, 100)) {
            val (printed, drawn) = render(page, "page-$page")
            assertEquals("page $page keeps the print's line count", printed, drawn)
        }
    }
}
