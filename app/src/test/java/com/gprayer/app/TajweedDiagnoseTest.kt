package com.gprayer.app

import android.graphics.Bitmap
import android.graphics.Canvas
import android.os.Looper
import android.text.Spanned
import android.text.style.ForegroundColorSpan
import android.view.View
import android.view.ViewGroup
import android.widget.TextView
import androidx.test.core.app.ApplicationProvider
import com.gprayer.app.core.Palette
import com.gprayer.app.core.Prefs
import com.gprayer.app.core.TajweedColors
import com.gprayer.app.core.TajweedPack
import com.gprayer.app.ui.views.WrittenPageView
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.FileOutputStream

/** Dumps what the page actually carries: how many coloured characters, and in which colour. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33], qualifiers = "ar-rEG-w411dp-h891dp-xxhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class TajweedDiagnoseTest {

    @Test
    fun dump() {
        val context = ApplicationProvider.getApplicationContext<android.content.Context>()
        Prefs.init(context)
        Prefs.tajweed = true
        val palette = Palette.of(context, true)
        val pack = TajweedPack.forContext(context)
        println("PACK=" + (pack != null))
        for (page in listOf(1, 2)) {
            val view = WrittenPageView(context)
            view.setPage(context, page, palette)
            view.measure(
                View.MeasureSpec.makeMeasureSpec(1080, View.MeasureSpec.EXACTLY),
                View.MeasureSpec.makeMeasureSpec(1900, View.MeasureSpec.EXACTLY)
            )
            view.layout(0, 0, 1080, 1900)
            val text = firstText(view)?.text
            val spans = (text as? Spanned)?.getSpans(0, text.length, ForegroundColorSpan::class.java) ?: emptyArray()
            val byColor = spans.groupBy { it.foregroundColor }.mapValues { (c, list) ->
                list.sumOf { s -> (text as Spanned).getSpanEnd(s) - (text as Spanned).getSpanStart(s) }
            }
            println("PAGE=$page TEXT_LEN=${text?.length} SPANS=${spans.size} CHARS_BY_COLOR=$byColor")
            val bitmap = Bitmap.createBitmap(1080, 1900, Bitmap.Config.ARGB_8888)
            view.draw(Canvas(bitmap))
            FileOutputStream("/tmp/diag-page-$page.png").use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
        }
        shadowOf(Looper.getMainLooper()).idle()
    }

    private fun firstText(view: View): TextView? {
        if (view is TextView) return view
        if (view is ViewGroup) for (i in 0 until view.childCount) firstText(view.getChildAt(i))?.let { return it }
        return null
    }
}
