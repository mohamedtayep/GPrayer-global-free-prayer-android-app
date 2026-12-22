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

/**
 * The large reading mode as it stands in 1.0.49, drawn for both themes on the same place.
 * No change is made here: this is the current state, for the design round to work from.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33], qualifiers = "ar-rEG-w411dp-h891dp-xxhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class LargeReadingShotTest {

    private fun idle(millis: Long) = shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(millis))

    private fun shot(theme: AppTheme, name: String) {
        val context = ApplicationProvider.getApplicationContext<Context>()
        Prefs.init(context)
        Prefs.language = "ar"
        Prefs.theme = theme
        Prefs.quranLargeReading = true
        Prefs.quranTextScale = 1f
        // the same place in both: the opening page, Al-Fatiha, first juz
        Prefs.continuePage = 1
        Prefs.continueSurah = 1
        val activity = Robolectric.buildActivity(QuranReaderActivity::class.java).setup().get()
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
        File("/tmp/large").mkdirs()
        FileOutputStream("/tmp/large/$name.png").use {
            bitmap.compress(Bitmap.CompressFormat.PNG, 100, it)
        }
        bitmap.recycle()
    }

    @Test
    fun largeReadingDay() {
        shot(AppTheme.WHITE, "large-day")
    }

    @Test
    fun largeReadingNight() {
        shot(AppTheme.DARK, "large-night")
    }
}
