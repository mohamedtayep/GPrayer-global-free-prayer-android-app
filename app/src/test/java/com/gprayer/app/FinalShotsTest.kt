package com.gprayer.app

import android.app.Activity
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
import java.time.Duration

/** لقطات نهائية من كود 230: الدرج، القائمة المنسدلة، قائمة السرعات، البالونة، التظليل. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33], qualifiers = "ar-rEG-w360dp-h780dp-xxhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class FinalShotsTest {

    private val out = File("/tmp/shots").apply { mkdirs() }
    private val context: Context get() = ApplicationProvider.getApplicationContext()

    private fun shootView(v: View, w: Int, h: Int, name: String) {
        v.measure(
            View.MeasureSpec.makeMeasureSpec(w, View.MeasureSpec.EXACTLY),
            View.MeasureSpec.makeMeasureSpec(h, View.MeasureSpec.EXACTLY)
        )
        v.layout(0, 0, w, h)
        shadowOf(Looper.getMainLooper()).idle()
        val bmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        v.draw(Canvas(bmp))
        FileOutputStream(File(out, "$name.png")).use { bmp.compress(Bitmap.CompressFormat.PNG, 100, it) }
        println("SHOT $name")
    }

    private fun shoot(activity: Activity, name: String) = shootView(activity.window.decorView, 1080, 2340, name)

    private fun imageReader(): MushafReaderActivity {
        com.gprayer.app.core.Fonts.renderOverride = true
        Prefs.init(context); Prefs.onboarded = true; Prefs.mushafTextMode = false; Prefs.nightTheme = true
        val a = Robolectric.buildActivity(MushafReaderActivity::class.java).setup().get()
        shoot(a, "tmp-warmup")
        return a
    }

    private fun textReader(): QuranReaderActivity {
        com.gprayer.app.core.Fonts.renderOverride = true
        Prefs.init(context); Prefs.onboarded = true; Prefs.mushafTextMode = true; Prefs.nightTheme = true
        val a = Robolectric.buildActivity(QuranReaderActivity::class.java).setup().get()
        shoot(a, "tmp-warmup")
        return a
    }

    @Test
    fun a1_imageDrawer() {
        val a = imageReader()
        a.openDrawerForTest()
        shadowOf(Looper.getMainLooper()).idle()
        shoot(a, "A1-image-drawer")
    }

    @Test
    fun a2_textDrawer() {
        val a = textReader()
        a.openPanel()
        shadowOf(Looper.getMainLooper()).idle()
        shoot(a, "A2-text-drawer")
    }

    @Test
    fun a3_speedPicker() {
        val a = imageReader()
        a.openScrollOptionsForTest()
        shadowOf(Looper.getMainLooper()).idle()
        val dialog = org.robolectric.shadows.ShadowAlertDialog.getLatestAlertDialog()
        if (dialog == null) { println("SHOT A3-speed-picker MISSING"); return }
        val w = dialog.window!!.decorView
        shootView(w, 1080, 2340, "A3-speed-picker")
        println("SPEEDDIALOG " + dialog.javaClass.simpleName)
    }

    @Test
    fun a4_textBalloon() {
        val a = textReader()
        a.openVerseForTest(2, 5)
        shadowOf(Looper.getMainLooper()).idle()
        shoot(a, "A4-text-balloon")
    }

    @Test
    fun a5_imageHighlight() {
        val a = imageReader()
        a.tapVerseForTest("1:1")
        shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(600))
        shoot(a, "A5-image-highlight")
    }

    @Test
    fun a6_scrollNumbers() {
        val a = imageReader()
        Prefs.mushafScrollMode = 1
        Prefs.mushafScrollSpeed = 10
        a.startAutoScrollForTest()
        shadowOf(Looper.getMainLooper()).idleFor(Duration.ofSeconds(4))
        val scroll = a.findViewById<android.widget.ScrollView>(R.id.pageScroll)
        val after4 = scroll.scrollY
        shadowOf(Looper.getMainLooper()).idleFor(Duration.ofSeconds(45))
        val after49 = scroll.scrollY
        println("SCROLLNUM after4s=" + after4 + " after49s=" + after49 + " running=" + a.isAutoScrollingForTest())
        a.stopAutoScrollForTest()
        shoot(a, "A6-after-scroll")
    }
}
