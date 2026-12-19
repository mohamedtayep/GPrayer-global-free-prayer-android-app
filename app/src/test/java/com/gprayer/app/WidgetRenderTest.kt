package com.gprayer.app

import android.content.Context
import android.widget.FrameLayout
import android.widget.ImageView
import androidx.test.core.app.ApplicationProvider
import com.gprayer.app.core.Prefs
import com.gprayer.app.widget.WidgetRenderer
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * The widget is drawn by the app and handed to the launcher as a bitmap, so nothing on the phone
 * fails loudly when it breaks: it just shows an empty card. This test draws the two designs the
 * picker offers and fails if a widget comes out blank.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33], qualifiers = "ar-rEG-w411dp-h891dp-xxhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class WidgetRenderTest {

    private fun filledShare(bitmap: android.graphics.Bitmap): Float {
        var filled = 0
        var total = 0
        for (x in 0 until bitmap.width step 4) {
            for (y in 0 until bitmap.height step 4) {
                total++
                if (bitmap.getPixel(x, y) != 0) filled++
            }
        }
        return if (total == 0) 0f else filled.toFloat() / total
    }

    @Test
    fun bothWidgetDesignsDrawSomething() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        Prefs.init(context)
        var checked = 0
        for (style in listOf("geometric", "minimal")) {
            val rendered = WidgetRenderer.renderWithAnchor(context, 250, 120, forceStyle = style)
            val bitmap = rendered.bitmap
            assertTrue("$style drew no bitmap", bitmap.width > 0 && bitmap.height > 0)
            val share = filledShare(bitmap)
            assertTrue("$style drew a blank card (filled=$share)", share > 0.05f)
            checked++
        }
        assertTrue("no design was checked", checked == 2)
    }
}
