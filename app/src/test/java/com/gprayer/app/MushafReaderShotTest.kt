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
        variant: String = "A"
    ) {
        val context = ApplicationProvider.getApplicationContext<Context>()
        Prefs.init(context)
        Prefs.language = "ar"
        Prefs.theme = if (night) AppTheme.DARK else AppTheme.WHITE
        val intent = Intent(context, MushafReaderActivity::class.java)
            .putExtra(MushafReaderActivity.EXTRA_PAGE, page)
            .putExtra(MushafReaderActivity.EXTRA_VARIANT, variant)
        val activity = Robolectric.buildActivity(MushafReaderActivity::class.java, intent).setup().get()
        if (openDrawer) activity.findViewById<View>(R.id.btnDrawer).performClick()
        shadowOf(Looper.getMainLooper()).idle()
        val root: View = activity.window.decorView
        val w = 1080
        val h = 2340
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
        shot(58, "variant-a", night = false, variant = "A")
        shot(58, "variant-b", night = false, variant = "B")
        shot(58, "variant-c", night = true, variant = "C")
        shot(2, "variant-a-drawer", night = false, openDrawer = true, variant = "A")
    }
}
