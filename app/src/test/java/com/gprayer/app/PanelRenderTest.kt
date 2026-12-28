package com.gprayer.app

import android.graphics.Bitmap
import android.graphics.Canvas
import android.os.Looper
import android.view.View
import android.widget.FrameLayout
import androidx.test.core.app.ApplicationProvider
import com.gprayer.app.core.Palette
import com.gprayer.app.core.Prefs
import com.gprayer.app.ui.ReaderPanel
import com.gprayer.app.ui.views.WrittenPageView
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.FileOutputStream

/** The one panel, drawn by the app's own view over a real page, in both modes. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33], qualifiers = "ar-rEG-w411dp-h891dp-xxhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class PanelRenderTest {

    @Test
    fun panelOverPage() {
        val context = ApplicationProvider.getApplicationContext<android.content.Context>()
        Prefs.init(context)
        for (night in booleanArrayOf(true, false)) {
            val palette = Palette.of(context, night)
            val root = FrameLayout(context)
            val page = WrittenPageView(context)
            page.setPage(context, 2, palette)
            root.addView(page, FrameLayout.LayoutParams(1080, 1900))
            val panel = ReaderPanel(context, palette, {}, {})
            root.addView(panel.build(), FrameLayout.LayoutParams(1080, FrameLayout.LayoutParams.WRAP_CONTENT, android.view.Gravity.BOTTOM))
            root.measure(
                View.MeasureSpec.makeMeasureSpec(1080, View.MeasureSpec.EXACTLY),
                View.MeasureSpec.makeMeasureSpec(1900, View.MeasureSpec.EXACTLY)
            )
            root.layout(0, 0, 1080, 1900)
            shadowOf(Looper.getMainLooper()).idle()
            val bitmap = Bitmap.createBitmap(1080, 1900, Bitmap.Config.ARGB_8888)
            val canvas = Canvas(bitmap)
            canvas.drawColor(if (night) 0xFF0E1512.toInt() else 0xFFF6F1E7.toInt())
            root.draw(canvas)
            val name = "/tmp/panel-" + (if (night) "night" else "day") + ".png"
            FileOutputStream(name).use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
            bitmap.recycle()
        }
    }
}
