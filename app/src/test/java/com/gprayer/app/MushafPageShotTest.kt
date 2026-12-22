package com.gprayer.app

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.os.Looper
import android.view.View
import androidx.test.core.app.ApplicationProvider
import com.gprayer.app.core.AppTheme
import com.gprayer.app.core.Prefs
import com.gprayer.app.ui.QuranReaderActivity
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File
import java.io.FileOutputStream
import java.time.Duration

/** The mushaf page as the reader sees it today, day and night, on the same page. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33], qualifiers = "ar-rEG-w411dp-h891dp-xxhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class MushafPageShotTest {

    private fun idle(millis: Long) = shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(millis))

    private fun shot(theme: AppTheme, name: String) {
        val context = ApplicationProvider.getApplicationContext<Context>()
        Prefs.init(context)
        Prefs.language = "ar"
        Prefs.theme = theme
        Prefs.quranLargeReading = false
        Prefs.quranContinuous = false
        Prefs.quranTextScale = 1f
        // page 50 is in the middle of Al-Baqarah
        Prefs.continuePage = 50
        Prefs.continueSurah = 2
        val intent = android.content.Intent(context, QuranReaderActivity::class.java)
            .putExtra(QuranReaderActivity.EXTRA_PAGE, 50)
        val activity = Robolectric.buildActivity(QuranReaderActivity::class.java, intent).setup().get()
        idle(80)
        val metrics = activity.resources.displayMetrics
        val root: View = activity.window.decorView
        for (pass in 0 until 3) {
            root.measure(
                View.MeasureSpec.makeMeasureSpec(metrics.widthPixels, View.MeasureSpec.EXACTLY),
                View.MeasureSpec.makeMeasureSpec(metrics.heightPixels, View.MeasureSpec.EXACTLY)
            )
            root.layout(0, 0, metrics.widthPixels, metrics.heightPixels)
            idle(40)
        }
        val bitmap = Bitmap.createBitmap(metrics.widthPixels, metrics.heightPixels, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bitmap)
        canvas.drawColor(if (theme == AppTheme.DARK) 0xFF0E1512.toInt() else 0xFFF6F1E7.toInt())
        root.draw(canvas)
        File("/tmp/mushaf").mkdirs()
        FileOutputStream("/tmp/mushaf/$name.png").use {
            bitmap.compress(Bitmap.CompressFormat.PNG, 100, it)
        }
        bitmap.recycle()
    }

    @Test
    fun pageFiftyDay() {
        shot(AppTheme.WHITE, "mushaf-page50-day")
    }

    @Test
    fun pageFiftyNight() {
        shot(AppTheme.DARK, "mushaf-page50-night")
    }
}
