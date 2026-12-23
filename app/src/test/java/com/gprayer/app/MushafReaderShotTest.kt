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
        landscape: Boolean = false,
        openSheet: Boolean = false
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
        if (openSheet) {
            com.gprayer.app.ui.AyahSheet(
                activity,
                com.gprayer.app.core.Palette.of(activity),
                3,
                7
            ).show()
        }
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
        shot(58, "drawer-day", night = false, openDrawer = true)
        shot(58, "drawer-night", night = true, openDrawer = true)
        shot(58, "sheet-day", night = false, openSheet = true)
    }
}
