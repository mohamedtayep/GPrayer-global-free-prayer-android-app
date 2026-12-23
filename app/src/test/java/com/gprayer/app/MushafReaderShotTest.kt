package com.gprayer.app

import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Canvas
import android.os.Looper
import android.view.View
import androidx.test.core.app.ApplicationProvider
import com.gprayer.app.core.AppTheme
import com.gprayer.app.core.Prefs
import com.gprayer.app.ui.MushafReaderActivity
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File
import java.io.FileOutputStream

/** The reader on the آيات design: the printed page, the thin bar, the strip and the four tools. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33], qualifiers = "ar-rEG-w411dp-h891dp-xxhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class MushafReaderShotTest {

    private fun shot(
        page: Int,
        name: String,
        night: Boolean,
        openDrawer: Boolean = false,
        paper: Int = 0,
        landscape: Boolean = false
    ) {
        val context = ApplicationProvider.getApplicationContext<Context>()
        Prefs.init(context)
        Prefs.language = "ar"
        Prefs.theme = if (night) AppTheme.DARK else AppTheme.WHITE
        Prefs.mushafPaper = paper
        Prefs.mushafNightPaper = paper
        val intent = Intent(context, MushafReaderActivity::class.java)
            .putExtra(MushafReaderActivity.EXTRA_PAGE, page)

        val activity = Robolectric.buildActivity(MushafReaderActivity::class.java, intent).setup().get()
        if (openDrawer) activity.findViewById<View>(R.id.btnDrawer).performClick()
        shadowOf(Looper.getMainLooper()).idle()
        val root: View = activity.window.decorView
        val w = if (landscape) 1560 else 720
        val h = if (landscape) 720 else 1560
        root.measure(
            View.MeasureSpec.makeMeasureSpec(w, View.MeasureSpec.EXACTLY),
            View.MeasureSpec.makeMeasureSpec(h, View.MeasureSpec.EXACTLY)
        )
        root.layout(0, 0, w, h)
        shadowOf(Looper.getMainLooper()).idle()
        val bitmap = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        root.draw(Canvas(bitmap))
        File("/tmp/mushaf").mkdirs()
        FileOutputStream("/tmp/mushaf/$name.png").use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
        bitmap.recycle()
    }

    @Test
    fun theReader() {
        shot(1, "first-day", night = false, paper = 0)
        shot(1, "first-night", night = true, paper = 0)
        shot(58, "wide-day", night = false, paper = 0)
        shot(58, "day-1", night = false, paper = 1)
        shot(58, "day-2", night = false, paper = 2)
        shot(58, "wide-night", night = true, paper = 0)
        shot(604, "last-day", night = false, paper = 0)
        shot(604, "last-night", night = true, paper = 0)
        shot(58, "night-1", night = true, paper = 1)
        shot(58, "night-2", night = true, paper = 2)
        shot(2, "drawer-final", night = false, openDrawer = true)
        shot(58, "land-day", night = false, landscape = true)
        shot(58, "land-night", night = true, landscape = true)
    }
}
