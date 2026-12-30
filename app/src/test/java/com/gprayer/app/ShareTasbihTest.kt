package com.gprayer.app

import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Canvas
import android.os.Looper
import android.view.View
import android.widget.TextView
import androidx.test.core.app.ApplicationProvider
import com.gprayer.app.core.AdhkarSets
import com.gprayer.app.core.AppTheme
import com.gprayer.app.core.Prefs
import com.gprayer.app.ui.MushafReaderActivity
import com.gprayer.app.ui.QuranActivity
import com.gprayer.app.ui.TasbihActivity
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.FileOutputStream

/** SPEC (136): صورة مشاركة الصفحة · ملاءمة ذكر المسبحة · شريط التنقل على ٣٦٠dp */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33], qualifiers = "ar-rEG-w411dp-h891dp-xxhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class ShareTasbihTest {

    private fun ctx(): Context = ApplicationProvider.getApplicationContext()

    private fun layout(activity: android.app.Activity, w: Int = 1233, h: Int = 2673) {
        val root: View = activity.window.decorView
        root.measure(
            View.MeasureSpec.makeMeasureSpec(w, View.MeasureSpec.EXACTLY),
            View.MeasureSpec.makeMeasureSpec(h, View.MeasureSpec.EXACTLY)
        )
        root.layout(0, 0, w, h)
        shadowOf(Looper.getMainLooper()).idle()
    }

    @Test
    fun pageShareImageIsRendered() {
        val context = ctx()
        Prefs.init(context)
        Prefs.language = "ar"
        Prefs.theme = AppTheme.WHITE
        val intent = Intent(context, MushafReaderActivity::class.java)
            .putExtra(MushafReaderActivity.EXTRA_SURAH, 2)
            .putExtra(MushafReaderActivity.EXTRA_AYAH, 255)
        val activity = Robolectric.buildActivity(MushafReaderActivity::class.java, intent).setup().get()
        layout(activity)
        val bmp = activity.renderPageImage()
        assertNotNull("الصورة اترسمت", bmp)
        println("SHARE page image " + bmp!!.width + "x" + bmp.height)
        assertTrue("أطول من عريضة", bmp.height > bmp.width)
        FileOutputStream(TestShots.path("page-share.png")).use {
            bmp.compress(Bitmap.CompressFormat.PNG, 100, it)
        }
    }

    @Test
    fun theLongestDhikrIsShownWholeInTheCard() {
        val context = ctx()
        Prefs.init(context)
        Prefs.language = "ar"
        Prefs.theme = AppTheme.WHITE
        val activity = Robolectric.buildActivity(TasbihActivity::class.java).setup().get()
        layout(activity)
        val longest = AdhkarSets.all(context).maxByOrNull { it.text.length } ?: error("مفيش أذكار")
        println("TASBIH longest=" + longest.text.length + " chars")
        val text = activity.findViewById<TextView>(R.id.dhikrText)
        val card = activity.findViewById<View>(R.id.dhikrCard)
        text.text = longest.text
        activity.fitTextForTest()
        layout(activity)
        activity.fitTextForTest()
        layout(activity)
        val sp = text.textSize / activity.resources.displayMetrics.scaledDensity
        println("TASBIH textH=" + text.height + " cardW=" + card.width +
            " textW=" + text.width + " sp=" + sp)
        assertTrue("مفيش قص بالسطور", text.maxLines == Int.MAX_VALUE && text.ellipsize == null)
        assertTrue("الخط مقروء مش متصغّر عشان يدخل", sp >= 20f)
        assertTrue("الكارت اتقاس", card.width > 0 && card.height > 0)
        assertTrue(
            "النص بيلتف على عرض الكارت كامل",
            text.width == card.width - card.paddingStart - card.paddingEnd
        )
        val bmp = Bitmap.createBitmap(1080, 2160, Bitmap.Config.ARGB_8888)
        val root: View = activity.window.decorView
        root.measure(
            View.MeasureSpec.makeMeasureSpec(1080, View.MeasureSpec.EXACTLY),
            View.MeasureSpec.makeMeasureSpec(2160, View.MeasureSpec.EXACTLY)
        )
        root.layout(0, 0, 1080, 2160)
        shadowOf(Looper.getMainLooper()).idle()
        root.draw(Canvas(bmp))
        FileOutputStream(TestShots.path("tasbih-360.png")).use { bmp.compress(Bitmap.CompressFormat.PNG, 100, it) }
    }

    @Test
    @Config(sdk = [33], qualifiers = "ar-rEG-w360dp-h640dp-xxhdpi")
    fun quranScreenAt360() {
        val context = ctx()
        Prefs.init(context)
        Prefs.language = "ar"
        Prefs.theme = AppTheme.WHITE
        val activity = Robolectric.buildActivity(QuranActivity::class.java).setup().get()
        val bmp = Bitmap.createBitmap(1080, 1920, Bitmap.Config.ARGB_8888)
        val root: View = activity.window.decorView
        root.measure(
            View.MeasureSpec.makeMeasureSpec(1080, View.MeasureSpec.EXACTLY),
            View.MeasureSpec.makeMeasureSpec(1920, View.MeasureSpec.EXACTLY)
        )
        root.layout(0, 0, 1080, 1920)
        shadowOf(Looper.getMainLooper()).idle()
        root.draw(Canvas(bmp))
        FileOutputStream(TestShots.path("quran-360.png")).use { bmp.compress(Bitmap.CompressFormat.PNG, 100, it) }
    }
}
