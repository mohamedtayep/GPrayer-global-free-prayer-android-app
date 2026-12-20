package com.gprayer.app

import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Canvas
import android.os.Looper
import androidx.test.core.app.ApplicationProvider
import com.gprayer.app.core.Prefs
import com.gprayer.app.ui.QuranReaderActivity
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.FileOutputStream

/**
 * SPEC: the Quran tab opens on the printed page of the mushaf, not on a text page and never on a
 * translation. This renders the reader to a PNG so the page can be looked at, not assumed.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33], qualifiers = "ar-rEG-w411dp-h891dp-xxhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class MushafPageShotTest {

    @Test
    fun theReaderDrawsThePrintedPage() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        Prefs.init(context)
        for (page in intArrayOf(1, 3)) {
            val intent = Intent(context, QuranReaderActivity::class.java).apply {
                putExtra(QuranReaderActivity.EXTRA_SURAH, 1)
                putExtra(QuranReaderActivity.EXTRA_AYAH, 1)
                putExtra(QuranReaderActivity.EXTRA_PAGE, page)
            }
            val controller = Robolectric.buildActivity(QuranReaderActivity::class.java, intent).setup()
            shadowOf(Looper.getMainLooper()).idle()
            val root = controller.get().window.decorView
            root.measure(
                android.view.View.MeasureSpec.makeMeasureSpec(1080, android.view.View.MeasureSpec.EXACTLY),
                android.view.View.MeasureSpec.makeMeasureSpec(1900, android.view.View.MeasureSpec.EXACTLY)
            )
            root.layout(0, 0, 1080, 1900)
            val bitmap = Bitmap.createBitmap(1080, 1900, Bitmap.Config.ARGB_8888)
            root.draw(Canvas(bitmap))
            FileOutputStream("/tmp/shot-mushaf-$page.png").use {
                bitmap.compress(Bitmap.CompressFormat.PNG, 100, it)
            }
        }
    }
}
