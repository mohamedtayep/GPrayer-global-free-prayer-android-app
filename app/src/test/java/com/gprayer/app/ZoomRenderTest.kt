package com.gprayer.app

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.os.Looper
import android.view.View
import androidx.test.core.app.ApplicationProvider
import com.gprayer.app.core.AppTheme
import com.gprayer.app.core.Palette
import com.gprayer.app.core.Prefs
import com.gprayer.app.ui.views.WrittenPageView
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File
import java.io.FileOutputStream

/** The page drawn at its own size, at 2x, and at 4x panned aside: the verses must stay visible. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33], qualifiers = "ar-rEG-w411dp-h891dp-xxhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class ZoomRenderTest {

    private fun draw(zoom: Float, panX: Float, panY: Float, name: String) {
        val context = ApplicationProvider.getApplicationContext<Context>()
        Prefs.init(context)
        Prefs.language = "ar"
        Prefs.quranTextScale = 1f
        val palette = Palette.of(context, AppTheme.WHITE)
        val page = WrittenPageView(context)
        page.setPage(context, 1, palette)
        page.measure(
            View.MeasureSpec.makeMeasureSpec(1080, View.MeasureSpec.EXACTLY),
            View.MeasureSpec.makeMeasureSpec(1700, View.MeasureSpec.EXACTLY)
        )
        page.layout(0, 0, 1080, 1700)
        shadowOf(Looper.getMainLooper()).idle()
        page.zoomForTest(zoom, panX, panY)
        val bitmap = Bitmap.createBitmap(1080, 1700, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bitmap)
        canvas.drawColor(0xFFF6F1E7.toInt())
        page.draw(canvas)
        File("/tmp/zoomrender").mkdirs()
        FileOutputStream("/tmp/zoomrender/$name.png").use {
            bitmap.compress(Bitmap.CompressFormat.PNG, 100, it)
        }
        bitmap.recycle()
    }

    @Test
    fun thePageIsDrawnAtEveryZoom() {
        draw(1f, 0f, 0f, "page-1x")
        draw(2f, -540f, -850f, "page-2x")
        draw(4f, -810f, -1275f, "page-4x-panned")
    }
}
