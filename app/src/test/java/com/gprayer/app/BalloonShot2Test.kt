package com.gprayer.app

import android.content.Context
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
import java.io.File
import java.io.FileOutputStream

/** لقطات البالونة بعد التصليح: تفسير / معاني الكلمات / سبب النزول على 2:255. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33], qualifiers = "ar-rEG-w360dp-h780dp-xxhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class BalloonShot2Test {

    private val context: Context get() = ApplicationProvider.getApplicationContext()

    private fun shot(activity: QuranReaderActivity, name: String) {
        val root = activity.window.decorView
        root.measure(
            android.view.View.MeasureSpec.makeMeasureSpec(1080, android.view.View.MeasureSpec.EXACTLY),
            android.view.View.MeasureSpec.makeMeasureSpec(2340, android.view.View.MeasureSpec.EXACTLY)
        )
        root.layout(0, 0, 1080, 2340)
        shadowOf(Looper.getMainLooper()).idle()
        val bmp = Bitmap.createBitmap(1080, 2340, Bitmap.Config.ARGB_8888)
        root.draw(Canvas(bmp))
        File("/tmp/balloon2").mkdirs()
        FileOutputStream("/tmp/balloon2/$name.png").use { bmp.compress(Bitmap.CompressFormat.PNG, 100, it) }
        bmp.recycle()
        println("SHOT2 $name saved")
    }

    @Test
    fun threeSections() {
        com.gprayer.app.core.Fonts.renderOverride = true
        Prefs.init(context); Prefs.onboarded = true; Prefs.mushafTextMode = true; Prefs.nightTheme = false
        val intent = android.content.Intent(context, QuranReaderActivity::class.java)
            .putExtra(QuranReaderActivity.EXTRA_SURAH, 2)
            .putExtra(QuranReaderActivity.EXTRA_AYAH, 255)
        val a = Robolectric.buildActivity(QuranReaderActivity::class.java, intent).setup().get()
        a.window.decorView.measure(
            android.view.View.MeasureSpec.makeMeasureSpec(1080, android.view.View.MeasureSpec.EXACTLY),
            android.view.View.MeasureSpec.makeMeasureSpec(2340, android.view.View.MeasureSpec.EXACTLY)
        )
        a.window.decorView.layout(0, 0, 1080, 2340)
        shadowOf(Looper.getMainLooper()).idle()

        a.openVerseForTest(2, 255)
        shadowOf(Looper.getMainLooper()).idle()
        val b = a.balloonForTest() ?: throw AssertionError("no balloon")
        b.tapForTest(4)   // تفسير
        shot(a, "tafsir")
        b.tapForTest(0)   // معاني الكلمات
        shot(a, "words")
        b.tapForTest(9)   // سبب النزول
        shot(a, "asbab")
    }
}
