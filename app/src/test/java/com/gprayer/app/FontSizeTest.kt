package com.gprayer.app

import android.content.Context
import android.os.Looper
import androidx.test.core.app.ApplicationProvider
import com.gprayer.app.core.Palette
import com.gprayer.app.core.Prefs
import com.gprayer.app.ui.views.WrittenPageView
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * SPEC: the page's type comes from the sheet's width, the size row scales it, and the choice is
 * kept - the next launch opens at the size the reader left the page at.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33], qualifiers = "ar-rEG-w411dp-h891dp-xxhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class FontSizeTest {

    private fun render(page: Int, widthPx: Int, heightPx: Int, shot: String? = null): WrittenPageView {
        val context = ApplicationProvider.getApplicationContext<Context>()
        Prefs.init(context)
        val view = WrittenPageView(context)
        view.setPage(context, page, Palette.of(context))
        val ex = android.view.View.MeasureSpec.makeMeasureSpec(widthPx, android.view.View.MeasureSpec.EXACTLY)
        val ey = android.view.View.MeasureSpec.makeMeasureSpec(heightPx, android.view.View.MeasureSpec.EXACTLY)
        view.measure(ex, ey)
        view.layout(0, 0, widthPx, heightPx)
        shadowOf(Looper.getMainLooper()).idle()
        val bitmap = android.graphics.Bitmap.createBitmap(widthPx, heightPx, android.graphics.Bitmap.Config.ARGB_8888)
        view.draw(android.graphics.Canvas(bitmap))
        if (shot != null) {
            java.io.FileOutputStream(shot).use { bitmap.compress(android.graphics.Bitmap.CompressFormat.PNG, 100, it) }
        }
        bitmap.recycle()
        return view
    }

    @Test
    fun theSizeRowReallyChangesThePage() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        Prefs.init(context)
        val sizes = LinkedHashMap<String, Float>()
        for ((name, scale) in listOf("small" to 0.85f, "medium" to 1f, "large" to 1.18f)) {
            Prefs.quranTextScale = scale
            val view = render(1, 1080, 1900, "/tmp/size-$name.png")
            sizes[name] = view.debugTextSizeSp()
        }
        println("sizes sp: $sizes")
        assertTrue("small is smaller than medium: $sizes", sizes["small"]!! < sizes["medium"]!! - 0.4f)
        assertTrue("large is not smaller than medium: $sizes", sizes["large"]!! >= sizes["medium"]!!)
        assertTrue("the page is readable at medium: $sizes", sizes["medium"]!! >= 20f)
    }

    @Test
    fun aWiderSheetSetsABiggerPage() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        Prefs.init(context)
        Prefs.quranTextScale = 1f
        val narrow = render(1, 720, 1400).debugTextSizeSp()
        val wide = render(1, 1080, 1900).debugTextSizeSp()
        println("narrow $narrow wide $wide")
        assertTrue("the wider sheet sets bigger type: $narrow < $wide", wide > narrow)
    }

    @Test
    fun theChoiceIsKept() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        Prefs.init(context)
        Prefs.quranTextScale = 1.18f
        val view = render(1, 1080, 1900)
        val drawn = view.debugTextSizeSp()
        // what the page is really drawn at is kept too, so the next page does not search again
        assertTrue("the drawn size is kept: ${Prefs.quranFontSize}", Prefs.quranFontSize > 0f)
        assertEquals(drawn, Prefs.quranFontSize, 0.6f)
        // a fresh start reads the same choice back
        Prefs.init(context)
        assertEquals(1.18f, Prefs.quranTextScale, 0.001f)
    }
}
