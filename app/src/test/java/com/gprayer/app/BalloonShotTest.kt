package com.gprayer.app

import android.app.Activity
import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.os.Looper
import android.view.View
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

/** لقطة البالونة والتفسير مفتوح، ولقطة تانية على «معاني الكلمات». */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33], qualifiers = "ar-rEG-w360dp-h780dp-xxhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class BalloonShotTest {

    private val out = File("/tmp/shots").apply { mkdirs() }
    private val context: Context get() = ApplicationProvider.getApplicationContext()

    private fun shoot(a: Activity, name: String) {
        val root = a.window.decorView
        root.measure(
            View.MeasureSpec.makeMeasureSpec(1080, View.MeasureSpec.EXACTLY),
            View.MeasureSpec.makeMeasureSpec(2340, View.MeasureSpec.EXACTLY)
        )
        root.layout(0, 0, 1080, 2340)
        shadowOf(Looper.getMainLooper()).idle()
        val bmp = Bitmap.createBitmap(1080, 2340, Bitmap.Config.ARGB_8888)
        root.draw(Canvas(bmp))
        FileOutputStream(File(out, "$name.png")).use { bmp.compress(Bitmap.CompressFormat.PNG, 100, it) }
        println("SHOT $name")
    }

    private fun reader(surah: Int, ayah: Int): QuranReaderActivity {
        com.gprayer.app.core.Fonts.renderOverride = true
        Prefs.init(context); Prefs.onboarded = true; Prefs.mushafTextMode = true; Prefs.nightTheme = true
        val intent = android.content.Intent(context, QuranReaderActivity::class.java)
            .putExtra(QuranReaderActivity.EXTRA_SURAH, surah)
            .putExtra(QuranReaderActivity.EXTRA_AYAH, ayah)
        val a = Robolectric.buildActivity(QuranReaderActivity::class.java, intent).setup().get()
        val root = a.window.decorView
        root.measure(
            View.MeasureSpec.makeMeasureSpec(1080, View.MeasureSpec.EXACTLY),
            View.MeasureSpec.makeMeasureSpec(2340, View.MeasureSpec.EXACTLY)
        )
        root.layout(0, 0, 1080, 2340)
        shadowOf(Looper.getMainLooper()).idle()
        return a
    }

    @Test
    fun balloonWithTafsir() {
        val a = reader(2, 255)
        a.openVerseForTest(2, 255)
        shadowOf(Looper.getMainLooper()).idle()
        val b = a.balloonForTest() ?: throw AssertionError("no balloon")
        b.tapForTest(4)   // أيقونة التفسير
        shadowOf(Looper.getMainLooper()).idle()
        println("TAFSIR text=" + com.gprayer.app.core.TafsirPack.tafsir(a, 2, 255)?.take(60))
        shoot(a, "B1-balloon-tafsir")
    }

    @Test
    fun balloonWithWords() {
        val a = reader(2, 255)
        a.openVerseForTest(2, 255)
        shadowOf(Looper.getMainLooper()).idle()
        val b = a.balloonForTest() ?: throw AssertionError("no balloon")
        b.tapForTest(0)   // أيقونة معاني الكلمات
        shadowOf(Looper.getMainLooper()).idle()
        println("WORDS=" + com.gprayer.app.core.WordMeanings.forAyah(a, 2, 255).size)
        shoot(a, "B2-balloon-words")
    }
}
