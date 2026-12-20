package com.gprayer.app

import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Canvas
import android.os.Looper
import androidx.test.core.app.ApplicationProvider
import com.gprayer.app.core.MushafPages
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
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit

/** SPEC: the last page of the mushaf, fetched the way the app fetches any page past the first pack. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33], qualifiers = "ar-rEG-w411dp-h891dp-xxhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class Page604ShotTest {

    /** A page in another juz: the header band's juz number must change with the page. */
    @Test
    fun pageThirty() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        Prefs.init(context)
        val latch = CountDownLatch(1)
        MushafPages.ensure(context, 30) { latch.countDown() }
        var waited = 0
        while (waited < 60 && latch.count > 0) {
            shadowOf(Looper.getMainLooper()).idle()
            Thread.sleep(500)
            waited++
        }
        val intent = Intent(context, QuranReaderActivity::class.java).apply {
            putExtra(QuranReaderActivity.EXTRA_SURAH, 2)
            putExtra(QuranReaderActivity.EXTRA_AYAH, 1)
            putExtra(QuranReaderActivity.EXTRA_PAGE, 30)
        }
        val controller = Robolectric.buildActivity(QuranReaderActivity::class.java, intent).setup()
        for (i in 0 until 20) {
            shadowOf(Looper.getMainLooper()).idle()
            Thread.sleep(150)
        }
        val root = controller.get().window.decorView
        root.measure(
            android.view.View.MeasureSpec.makeMeasureSpec(1080, android.view.View.MeasureSpec.EXACTLY),
            android.view.View.MeasureSpec.makeMeasureSpec(2200, android.view.View.MeasureSpec.EXACTLY)
        )
        root.layout(0, 0, 1080, 2200)
        val bitmap = Bitmap.createBitmap(1080, 2200, Bitmap.Config.ARGB_8888)
        root.draw(Canvas(bitmap))
        FileOutputStream("/tmp/shots/09-page-30.png").use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
    }

    @Test
    fun theLastPage() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        Prefs.init(context)
        val latch = CountDownLatch(1)
        MushafPages.ensure(context, 604) { latch.countDown() }
        var waited = 0
        while (waited < 90 && latch.count > 0) {
            shadowOf(Looper.getMainLooper()).idle()
            Thread.sleep(500)
            waited++
        }
        println("page 604 file: " + (MushafPages.existing(context, 604)?.absolutePath ?: "MISSING"))

        val intent = Intent(context, QuranReaderActivity::class.java).apply {
            putExtra(QuranReaderActivity.EXTRA_SURAH, 114)
            putExtra(QuranReaderActivity.EXTRA_AYAH, 1)
            putExtra(QuranReaderActivity.EXTRA_PAGE, 604)
        }
        val controller = Robolectric.buildActivity(QuranReaderActivity::class.java, intent).setup()
        // The page image is decoded on a background thread now: give it a moment, then idle.
        for (i in 0 until 20) {
            shadowOf(Looper.getMainLooper()).idle()
            Thread.sleep(150)
        }
        shadowOf(Looper.getMainLooper()).idle()
        val root = controller.get().window.decorView
        root.measure(
            android.view.View.MeasureSpec.makeMeasureSpec(1080, android.view.View.MeasureSpec.EXACTLY),
            android.view.View.MeasureSpec.makeMeasureSpec(2200, android.view.View.MeasureSpec.EXACTLY)
        )
        root.layout(0, 0, 1080, 2200)
        val bitmap = Bitmap.createBitmap(1080, 2200, Bitmap.Config.ARGB_8888)
        root.draw(Canvas(bitmap))
        FileOutputStream("/tmp/shots/09-page-604.png").use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
    }
}
