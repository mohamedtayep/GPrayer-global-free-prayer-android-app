package com.gprayer.app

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

/**
 * لقطات القارئ النصي (QuranReaderActivity) — وضع النص، ليلي ونهاري:
 * الدرج · البالونة · شريط التلاوة · لستة القرّاء.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33], qualifiers = "ar-rEG-w360dp-h780dp-xxhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class ReaderTextShotsTest {

    private val out = File("/tmp/shots").apply { mkdirs() }
    private val context: Context get() = ApplicationProvider.getApplicationContext()

    private fun shoot(activity: android.app.Activity, name: String) {
        val root = activity.window.decorView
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

    private fun reader(night: Boolean): QuranReaderActivity {
        com.gprayer.app.core.Fonts.renderOverride = true
        Prefs.init(context)
        Prefs.onboarded = true
        Prefs.mushafTextMode = true
        Prefs.nightTheme = night
        val c = Robolectric.buildActivity(QuranReaderActivity::class.java).setup()
        shadowOf(Looper.getMainLooper()).idle()
        return c.get()
    }

    @Test
    fun drawer() {
        for (night in listOf(true, false)) {
            val a = reader(night)
            runCatching { a.openPanel() }
            shadowOf(Looper.getMainLooper()).idle()
            shoot(a, if (night) "61-text-drawer-night" else "61-text-drawer-day")
        }
    }

    @Test
    fun balloon() {
        for (night in listOf(true, false)) {
            val a = reader(night)
            runCatching { a.openVerseForTest(2, 5) }
            shadowOf(Looper.getMainLooper()).idle()
            shoot(a, if (night) "62-text-balloon-night" else "62-text-balloon-day")
        }
    }

    @Test
    fun listenBar() {
        for (night in listOf(true, false)) {
            val a = reader(night)
            runCatching { a.openFullPlayerForTest() }
            shadowOf(Looper.getMainLooper()).idle()
            shoot(a, if (night) "63-text-player-night" else "63-text-player-day")
        }
    }

    @Test
    fun reciterSheet() {
        for (night in listOf(true, false)) {
            val a = reader(night)
            a.openReciterSheetForTest()
            shadowOf(Looper.getMainLooper()).idle()
            shoot(a, if (night) "64-text-reciter-sheet-night" else "64-text-reciter-sheet-day")
        }
    }

    private fun readerAt(surah: Int, night: Boolean): QuranReaderActivity {
        com.gprayer.app.core.Fonts.renderOverride = true
        Prefs.init(context)
        Prefs.onboarded = true
        Prefs.mushafTextMode = true
        Prefs.nightTheme = night
        val intent = android.content.Intent(context, QuranReaderActivity::class.java)
            .putExtra(QuranReaderActivity.EXTRA_SURAH, surah)
            .putExtra(QuranReaderActivity.EXTRA_AYAH, 1)
        val c = Robolectric.buildActivity(QuranReaderActivity::class.java, intent).setup()
        shadowOf(Looper.getMainLooper()).idle()
        return c.get()
    }

    @Test
    fun cleanPage() {
        for (night in listOf(true, false)) {
            val a = readerAt(2, night)
            shoot(a, if (night) "71-text-page-night" else "71-text-page-day")
        }
    }

    @Test
    fun cleanPageRealFont() {
        // نفس الصفحة بالخط الحقيقي (المصحف) — عشان نقارن عرض السطور من غير تبديل الخط
        com.gprayer.app.core.Fonts.renderOverride = true
        Prefs.init(context)
        Prefs.onboarded = true
        Prefs.mushafTextMode = true
        Prefs.nightTheme = true
        val intent = android.content.Intent(context, QuranReaderActivity::class.java)
            .putExtra(QuranReaderActivity.EXTRA_SURAH, 2)
            .putExtra(QuranReaderActivity.EXTRA_AYAH, 1)
        com.gprayer.app.core.Fonts.renderOverride = false
        val c = Robolectric.buildActivity(QuranReaderActivity::class.java, intent).setup()
        shadowOf(Looper.getMainLooper()).idle()
        shoot(c.get(), "72-text-page-realfont-night")
    }
}
