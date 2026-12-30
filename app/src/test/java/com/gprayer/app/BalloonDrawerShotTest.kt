package com.gprayer.app

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.os.Looper
import android.view.View
import androidx.test.core.app.ApplicationProvider
import com.gprayer.app.core.Prefs
import com.gprayer.app.ui.MushafReaderActivity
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

/** أربع لقطات: البالونة مفتوحة والدرج مطوي، في الوضعين. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33], qualifiers = "ar-rEG-w360dp-h780dp-xxhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class BalloonDrawerShotTest {

    private val context: Context get() = ApplicationProvider.getApplicationContext()

    private fun shot(root: View, name: String) {
        root.measure(
            View.MeasureSpec.makeMeasureSpec(1080, View.MeasureSpec.EXACTLY),
            View.MeasureSpec.makeMeasureSpec(2340, View.MeasureSpec.EXACTLY)
        )
        root.layout(0, 0, 1080, 2340)
        shadowOf(Looper.getMainLooper()).idle()
        val bmp = Bitmap.createBitmap(1080, 2340, Bitmap.Config.ARGB_8888)
        root.draw(Canvas(bmp))
        File("/tmp/shots").mkdirs()
        FileOutputStream("/tmp/shots/$name.png").use { bmp.compress(Bitmap.CompressFormat.PNG, 100, it) }
        bmp.recycle()
        println("SHOT4 $name saved")
    }

    @Test
    fun textReader() {
        com.gprayer.app.core.Fonts.renderOverride = true
        Prefs.init(context); Prefs.onboarded = true; Prefs.mushafTextMode = true; Prefs.nightTheme = false
        val intent = android.content.Intent(context, QuranReaderActivity::class.java)
            .putExtra(QuranReaderActivity.EXTRA_SURAH, 2)
            .putExtra(QuranReaderActivity.EXTRA_AYAH, 255)
        val a = Robolectric.buildActivity(QuranReaderActivity::class.java, intent).setup().get()
        val root = a.window.decorView
        shot(root, "d0-text-base")
        a.openVerseForTest(2, 255)
        shadowOf(Looper.getMainLooper()).idle()
        val b = a.balloonForTest() ?: throw AssertionError("no balloon")
        b.tapForTest(4)
        shot(root, "d1-text-open")
        b.dismiss()
        shadowOf(Looper.getMainLooper()).idle()
        println("SHOT4 text collapsed=" + b.isCollapsedForTest() + " handle=" + b.edgeHandleVisibleForTest())
        shot(root, "d2-text-collapsed")
    }

    @Test
    fun imageReader() {
        com.gprayer.app.core.Fonts.renderOverride = true
        Prefs.init(context); Prefs.onboarded = true; Prefs.mushafTextMode = false; Prefs.nightTheme = false
        val intent = android.content.Intent(context, MushafReaderActivity::class.java)
        val a = Robolectric.buildActivity(MushafReaderActivity::class.java, intent).setup().get()
        val root = a.window.decorView
        shot(root, "d3-image-base")
        a.balloonForTest(2, 255)
        shadowOf(Looper.getMainLooper()).idle()
        val b = a.balloonInstanceForTest() ?: throw AssertionError("no balloon")
        b.tapForTest(4)
        shot(root, "d4-image-open")
        b.dismiss()
        shadowOf(Looper.getMainLooper()).idle()
        println("SHOT4 image collapsed=" + b.isCollapsedForTest() + " handle=" + b.edgeHandleVisibleForTest())
        shot(root, "d5-image-collapsed")
    }
}
