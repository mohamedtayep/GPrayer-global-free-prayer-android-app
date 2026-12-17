package com.gprayer.app

import android.app.Activity
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Canvas
import android.os.Looper
import android.view.View
import androidx.test.core.app.ApplicationProvider
import com.gprayer.app.core.AppTheme
import com.gprayer.app.core.CalcMethod
import com.gprayer.app.core.Prefs
import com.gprayer.app.ui.MainActivity
import com.gprayer.app.ui.QuranReaderActivity
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File
import java.io.FileOutputStream

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33], qualifiers = "ar-rEG-w360dp-h800dp-xxhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class Check103Test {
    private val outDir: File by lazy { File("build/screenshots/check").apply { mkdirs() } }

    private fun base(theme: AppTheme) {
        val c = ApplicationProvider.getApplicationContext<Context>()
        Prefs.init(c)
        Prefs.lat = 30.0444; Prefs.lon = 31.2357; Prefs.city = "القاهرة"
        Prefs.hasLocation = true; Prefs.firstRunDone = true; Prefs.onboarded = true
        Prefs.method = CalcMethod.EGYPTIAN; Prefs.autoNight = false
        Prefs.theme = theme; Prefs.language = "ar"
        Prefs.mushafImages = true; Prefs.quranFontSize = 0f; Prefs.quranPageMode = true
    }

    private fun shoot(a: Activity, name: String) {
        for (i in 0 until 25) { Shadows.shadowOf(Looper.getMainLooper()).idle(); Thread.sleep(50) }
        val w = 1080; val h = 2400
        val d: View = a.window.decorView
        val ws = View.MeasureSpec.makeMeasureSpec(w, View.MeasureSpec.EXACTLY)
        val hs = View.MeasureSpec.makeMeasureSpec(h, View.MeasureSpec.EXACTLY)
        d.measure(ws, hs); d.layout(0, 0, w, h)
        Shadows.shadowOf(Looper.getMainLooper()).idle()
        d.measure(ws, hs); d.layout(0, 0, w, h)
        val b = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        d.draw(Canvas(b))
        FileOutputStream(File(outDir, name)).use { b.compress(Bitmap.CompressFormat.PNG, 100, it) }
        println("saved $name")
    }

    @Test
    fun dark() {
        base(AppTheme.DARK)
        shoot(Robolectric.buildActivity(MainActivity::class.java,
            Intent(ApplicationProvider.getApplicationContext(), MainActivity::class.java)
                .putExtra(MainActivity.EXTRA_STAY, true)).setup().get(), "main_dark.png")
        shoot(Robolectric.buildActivity(QuranReaderActivity::class.java,
            Intent(ApplicationProvider.getApplicationContext(), QuranReaderActivity::class.java)
                .putExtra(QuranReaderActivity.EXTRA_PAGE, 3)).setup().get(), "reader_dark.png")
    }

    @Test
    fun aqsa() {
        base(AppTheme.AQSA)
        shoot(Robolectric.buildActivity(MainActivity::class.java,
            Intent(ApplicationProvider.getApplicationContext(), MainActivity::class.java)
                .putExtra(MainActivity.EXTRA_STAY, true)).setup().get(), "main_aqsa.png")
    }
}
