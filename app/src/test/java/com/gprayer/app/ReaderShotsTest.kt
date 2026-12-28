package com.gprayer.app

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.os.Looper
import android.view.View
import androidx.test.core.app.ApplicationProvider
import com.gprayer.app.core.Prefs
import com.gprayer.app.ui.MushafReaderActivity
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
 * لقطات حقيقية من شاشة القارئ نفسها (مش layouts موك): الدرج مفتوح، والمشغّل بحالتيه.
 * 360×780dp على xxhdpi = 1080×2340px، نفس مقاس الموك بالظبط.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33], qualifiers = "ar-rEG-w360dp-h780dp-xxhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class ReaderShotsTest {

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

    private fun reader(night: Boolean = true): MushafReaderActivity {
        com.gprayer.app.core.Fonts.renderOverride = true
        Prefs.init(context)
        Prefs.onboarded = true
        Prefs.mushafTextMode = false
        Prefs.nightTheme = night
        val c = Robolectric.buildActivity(MushafReaderActivity::class.java).setup()
        shadowOf(Looper.getMainLooper()).idle()
        return c.get()
    }

    @Test
    fun balloon() {
        for (night in listOf(true, false)) {
            val a = reader(night)
            runCatching { a.balloonForTest(2, 5) }
            shadowOf(Looper.getMainLooper()).idle()
            shoot(a, if (night) "32-reader-balloon-night" else "32-reader-balloon-day")
        }
    }

    @Test
    fun playerStates() {
        for (night in listOf(true, false)) {
            val a = reader(night)
            runCatching { a.miniPlayerForTest() }
            shadowOf(Looper.getMainLooper()).idle()
            shoot(a, if (night) "33-player-mini-night" else "33-player-mini-day")
            runCatching { a.fullPlayerForTest() }
            shadowOf(Looper.getMainLooper()).idle()
            shoot(a, if (night) "34-player-full-night" else "34-player-full-day")
        }
    }

    @Test
    fun drawerOpen() {
        for (night in listOf(true, false)) {
            val a = reader(night)
            runCatching { a.findViewById<View>(R.id.btnDrawer).performClick() }
            shadowOf(Looper.getMainLooper()).idle()
            shoot(a, if (night) "31-reader-drawer-night" else "31-reader-drawer-day")
        }
    }

    @Test
    fun reciterSheet() {
        for (night in listOf(true, false)) {
            val a = reader(night)
            a.openReciterSheetForTest()
            shadowOf(Looper.getMainLooper()).idle()
            shoot(a, if (night) "51-reciter-sheet-night" else "51-reciter-sheet-day")
        }
    }
}
