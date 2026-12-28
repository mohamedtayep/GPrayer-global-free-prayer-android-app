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

/** جولة استخدام مصوّرة: كل خطوة بتتاخد صورة عشان نطلّع قايمة أخطاء بالأدلة. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33], qualifiers = "ar-rEG-w360dp-h780dp-xxhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class UsagePassTest {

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

    private fun imageReader(): MushafReaderActivity {
        com.gprayer.app.core.Fonts.renderOverride = true
        Prefs.init(context); Prefs.onboarded = true; Prefs.mushafTextMode = false; Prefs.nightTheme = true
        return Robolectric.buildActivity(MushafReaderActivity::class.java).setup().get()
    }

    private fun textReader(): QuranReaderActivity {
        com.gprayer.app.core.Fonts.renderOverride = true
        Prefs.init(context); Prefs.onboarded = true; Prefs.mushafTextMode = true; Prefs.nightTheme = true
        return Robolectric.buildActivity(QuranReaderActivity::class.java).setup().get()
    }

    @Test
    fun imagePass() {
        val a = imageReader()
        shoot(a, "80-image-home")
        runCatching { a.balloonForTest(2, 5) }
        shadowOf(Looper.getMainLooper()).idle()
        shoot(a, "81-image-balloon")
        runCatching { a.findViewById<View>(R.id.btnDrawer).performClick() }
        shadowOf(Looper.getMainLooper()).idle()
        shoot(a, "82-image-drawer")
        runCatching { a.miniPlayerForTest() }
        shadowOf(Looper.getMainLooper()).idle()
        shoot(a, "83-image-mini")
        runCatching { a.fullPlayerForTest() }
        shadowOf(Looper.getMainLooper()).idle()
        shoot(a, "84-image-full")
    }

    @Test
    fun textPass() {
        val a = textReader()
        shoot(a, "90-text-home")
        runCatching { a.openVerseForTest(2, 5) }
        shadowOf(Looper.getMainLooper()).idle()
        shoot(a, "91-text-balloon")
        runCatching { a.openPanel() }
        shadowOf(Looper.getMainLooper()).idle()
        shoot(a, "92-text-drawer")
        runCatching { a.openFullPlayerForTest() }
        shadowOf(Looper.getMainLooper()).idle()
        shoot(a, "93-text-full")
    }
}
