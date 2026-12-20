package com.gprayer.app

import android.graphics.Bitmap
import android.graphics.Canvas
import android.view.View
import androidx.test.core.app.ApplicationProvider
import com.gprayer.app.core.Palette
import com.gprayer.app.core.Prefs
import com.gprayer.app.core.TajweedColors
import com.gprayer.app.ui.views.WrittenPageView
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.FileOutputStream
import kotlin.math.abs

/**
 * The colour has to reach the pixels. A span in the text object is not the same thing as a
 * coloured glyph, so this counts pixels of each of the six colours in the rendered page.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33], qualifiers = "ar-rEG-w411dp-h891dp-xxhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class TajweedPixelTest {

    private var lastView: View? = null

    private fun render(night: Boolean, tajweed: Boolean): Bitmap {
        val context = ApplicationProvider.getApplicationContext<android.content.Context>()
        Prefs.init(context)
        Prefs.tajweed = tajweed
        val palette = Palette.of(context, night)
        val view = WrittenPageView(context)
        view.setPage(context, 2, palette)
        val frame = android.widget.FrameLayout(context)
        frame.setBackgroundColor(palette.bg)
        frame.addView(view)
        frame.measure(
            View.MeasureSpec.makeMeasureSpec(1080, View.MeasureSpec.EXACTLY),
            View.MeasureSpec.makeMeasureSpec(1900, View.MeasureSpec.EXACTLY)
        )
        frame.layout(0, 0, 1080, 1900)
        val bitmap = Bitmap.createBitmap(1080, 1900, Bitmap.Config.ARGB_8888)
        frame.draw(Canvas(bitmap))
        lastView = view
        return bitmap
    }

    private fun firstText(v: View): android.widget.TextView? {
        if (v is android.widget.TextView) return v
        if (v is android.view.ViewGroup) for (i in 0 until v.childCount) firstText(v.getChildAt(i))?.let { return it }
        return null
    }

    /** The body's own box inside the page, so the frame's gold is never counted as a rule. */
    private fun bodyBounds(root: View, text: android.widget.TextView): android.graphics.Rect {
        var x = 0
        var y = 0
        var v: View? = text
        while (v != null && v !== root) {
            x += v.left
            y += v.top
            v = v.parent as? View
        }
        return android.graphics.Rect(x, y, x + text.width, y + text.height)
    }

    private fun count(bitmap: Bitmap, color: Int, tolerance: Int = 24, within: android.graphics.Rect? = null): Int {
        var hits = 0
        val r = (color shr 16) and 0xFF
        val g = (color shr 8) and 0xFF
        val b = color and 0xFF
        val x0 = within?.left ?: 0
        val x1 = within?.right?.coerceAtMost(bitmap.width) ?: bitmap.width
        val y0 = within?.top ?: 0
        val y1 = within?.bottom?.coerceAtMost(bitmap.height) ?: bitmap.height
        for (y in y0 until y1 step 2) {
            for (x in x0 until x1 step 2) {
                val p = bitmap.getPixel(x, y)
                if (abs(((p shr 16) and 0xFF) - r) <= tolerance &&
                    abs(((p shr 8) and 0xFF) - g) <= tolerance &&
                    abs((p and 0xFF) - b) <= tolerance
                ) hits++
            }
        }
        return hits
    }

    @Before
    fun freshSettings() {
        TestState.reset(androidx.test.core.app.ApplicationProvider.getApplicationContext())
    }

    @Test
    fun theSixColoursReachThePixels() {
        for (night in listOf(true, false)) {
            val bitmap = render(night, true)
            val name = if (night) "pixel-night" else "pixel-day"
            FileOutputStream("/tmp/$name.png").use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
            val tv = firstText(lastView!!)
            // The page's frame is gold, and the rule colours are close to it: counted over the
            // whole sheet the frame alone read as a coloured rule. The body's own box is the
            // surface a rule can appear on.
            val box = bodyBounds(lastView!!, tv!!)
            println("BODY night=$night box=$box")
            val counts = listOf(
                TajweedColors.MADD, TajweedColors.GHUNNAH, TajweedColors.QALQALAH,
                TajweedColors.IKHFA, TajweedColors.IDGHAM, TajweedColors.IQLAB
            ).associateWith { count(bitmap, TajweedColors.colorFor(it, night)!!, within = box) }
            val sp = (tv?.text as? android.text.Spanned)
            val spanCount = sp?.getSpans(0, sp.length, android.text.style.ForegroundColorSpan::class.java)?.size ?: -1
            println("PIXELS night=$night spans=$spanCount tajweed=${Prefs.tajweed} $counts")
            val families = counts.values.count { it > 40 }
            assertTrue("night=$night only $families families reached the pixels: $counts", families >= 3)
        }
    }

    @Test
    fun withTheSwitchOffNoRuleColourAppears() {
        val bitmap = render(true, false)
        val box = bodyBounds(lastView!!, firstText(lastView!!)!!)
        val counts = listOf(
            TajweedColors.MADD, TajweedColors.GHUNNAH, TajweedColors.QALQALAH,
            TajweedColors.IKHFA, TajweedColors.IDGHAM, TajweedColors.IQLAB
        ).associateWith { count(bitmap, TajweedColors.colorFor(it, true)!!, within = box) }
        println("PIXELS off $counts")
        assertTrue("colours appeared with the switch off: $counts", counts.values.all { it < 40 })
    }
}
