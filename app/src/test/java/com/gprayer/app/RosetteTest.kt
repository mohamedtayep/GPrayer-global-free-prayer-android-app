package com.gprayer.app

import android.graphics.Bitmap
import android.graphics.Canvas
import android.os.Looper
import android.view.View
import androidx.test.core.app.ApplicationProvider
import com.gprayer.app.core.Prefs
import com.gprayer.app.ui.views.WrittenPageView
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.FileOutputStream

/** The printed ayah mark, on the pages Main named. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33], qualifiers = "ar-rEG-w411dp-h891dp-xxhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class RosetteTest {
    @Test
    fun bothModes() {
        val context = ApplicationProvider.getApplicationContext<android.content.Context>()
        Prefs.init(context)
        for (night in booleanArrayOf(false, true)) {
            for (page in intArrayOf(2, 49)) {
                val view = WrittenPageView(context)
                view.setPage(context, page, com.gprayer.app.core.Palette.of(context, night))
                view.measure(
                    View.MeasureSpec.makeMeasureSpec(1080, View.MeasureSpec.EXACTLY),
                    View.MeasureSpec.makeMeasureSpec(1900, View.MeasureSpec.EXACTLY)
                )
                view.layout(0, 0, 1080, 1900)
                shadowOf(Looper.getMainLooper()).idle()
                val bitmap = Bitmap.createBitmap(1080, 1900, Bitmap.Config.ARGB_8888)
                val canvas = Canvas(bitmap)
                canvas.drawColor(
                    if (night) 0xFF0E1512.toInt() else 0xFFF6F1E7.toInt()
                )
                view.draw(canvas)
                val name = "/tmp/mode-" + (if (night) "night" else "day") + "-" + page + ".png"
                FileOutputStream(name).use {
                    bitmap.compress(Bitmap.CompressFormat.PNG, 100, it)
                }
                bitmap.recycle()
            }
        }
    }
}
