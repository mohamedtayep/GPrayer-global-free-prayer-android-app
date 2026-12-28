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

/** The framed page as it will look: the Fatiha and a page of Al-Baqarah, day and night. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33], qualifiers = "ar-rEG-w411dp-h891dp-xxhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class FrameShotsTest {

    private fun render(page: Int, theme: AppTheme, name: String) {
        val context = ApplicationProvider.getApplicationContext<Context>()
        Prefs.init(context)
        Prefs.language = "ar"
        Prefs.quranTextScale = 1f
        val palette = Palette.of(context, theme)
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
        canvas.drawColor(palette.bg)
        view.draw(canvas)
        File("/tmp/frame").mkdirs()
        FileOutputStream("/tmp/frame/$name.png").use {
            bitmap.compress(Bitmap.CompressFormat.PNG, 100, it)
        }
        bitmap.recycle()
    }

    @Test
    fun theFrameInBothThemes() {
        render(1, AppTheme.WHITE, "frame-fatiha-day")
        render(1, AppTheme.DARK, "frame-fatiha-night")
        render(50, AppTheme.WHITE, "frame-baqarah-day")
        render(50, AppTheme.DARK, "frame-baqarah-night")
    }
}
