package com.gprayer.app

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import androidx.test.core.app.ApplicationProvider
import com.gprayer.app.core.Prefs
import com.gprayer.app.widget.WidgetRenderer
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.FileOutputStream

/**
 * SPEC: day 1 — visual proof that removing the painted countdown left the layout intact:
 * the image is rendered without it and the anchor where the Chronometer will sit is
 * outlined in red, so an overlap or a clipped edge is visible at a glance.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33])
class Day1WidgetShotTest {

    private fun shoot(style: String, w: Int, h: Int, name: String) {
        val context = ApplicationProvider.getApplicationContext<Context>()
        Prefs.init(context)
        val rendered = WidgetRenderer.renderWithAnchor(context, w, h, forceStyle = style)
        val anchor = rendered.countdown
        assertNotNull("$style $w x $h has no countdown anchor", anchor)
        val bitmap = rendered.bitmap.copy(Bitmap.Config.ARGB_8888, true)
        val canvas = Canvas(bitmap)
        val paint = Paint(Paint.ANTI_ALIAS_FLAG)
        paint.style = Paint.Style.STROKE
        paint.strokeWidth = 2f
        paint.color = Color.RED
        val top = anchor!!.baseline - anchor.textSizePx
        val left = 4f
        val right = bitmap.width - 4f
        canvas.drawRect(left, top, right, anchor.baseline + anchor.textSizePx * 0.25f, paint)
        assertTrue("anchor is outside the widget: $anchor", anchor.baseline > 0 && anchor.baseline < bitmap.height)
        FileOutputStream("/tmp/shot-widget-$name.png").use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
    }

    @Test
    fun geometricCompact() = shoot("geometric", 110, 110, "geo-110")

    @Test
    fun geometricWide() = shoot("geometric", 250, 110, "geo-250")

    @Test
    fun geometricFull() = shoot("geometric", 250, 250, "geo-250x250")

    @Test
    fun minimalSquare() = shoot("minimal", 110, 110, "minimal-110")
}
