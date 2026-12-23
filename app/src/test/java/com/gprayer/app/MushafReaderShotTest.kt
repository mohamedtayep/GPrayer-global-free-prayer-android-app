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
import com.gprayer.app.ui.views.MushafPageImageView
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File
import java.io.FileOutputStream

/**
 * The reader as it is drawn: the page edge to edge at the screen's width, the bar under it with
 * the drawer handle, the juz, the page and the surah, and the verse fill on the page itself.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33], qualifiers = "ar-rEG-w411dp-h891dp-xxhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class MushafReaderShotTest {

    private fun shot(page: Int, name: String, night: Boolean, verse: String? = null) {
        val context = ApplicationProvider.getApplicationContext<Context>()
        Prefs.init(context)
        Prefs.language = "ar"
        Prefs.theme = if (night) AppTheme.DARK else AppTheme.WHITE
        val intent = Intent(context, MushafReaderActivity::class.java)
            .putExtra(MushafReaderActivity.EXTRA_PAGE, page)

        val activity = Robolectric.buildActivity(MushafReaderActivity::class.java, intent).setup().get()
        activity.findViewById<MushafPageImageView>(R.id.pageImage).highlight = verse
        shadowOf(Looper.getMainLooper()).idle()
        val root: View = activity.window.decorView
        val w = 540
        val h = 1080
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
        shot(3, "bar-3-day", night = false)
        shot(3, "bar-3-day-lit", night = false, verse = "2:13")
        shot(3, "bar-3-night-lit", night = true, verse = "2:13")
    }
}
