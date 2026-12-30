package com.gprayer.app

import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Canvas
import android.os.Looper
import android.view.View
import android.widget.ScrollView
import androidx.test.core.app.ApplicationProvider
import com.gprayer.app.core.AppTheme
import com.gprayer.app.core.Prefs
import com.gprayer.app.ui.MushafReaderActivity
import com.gprayer.app.ui.views.MushafPageImageView
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.FileOutputStream
import java.time.Duration

/** الدرج بيتفتح ويتقفل والتمرير بيكمل من نفس المكان. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33], qualifiers = "ar-rEG-w360dp-h720dp-hdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class DrawerScrollTest {

    private var n = 0

    private fun frame(view: View) {
        val b = Bitmap.createBitmap(360, 720, Bitmap.Config.ARGB_8888)
        val c = Canvas(b)
        c.scale(360f / view.width, 720f / view.height)
        view.draw(c)
        val name = String.format(java.util.Locale.ROOT, TestShots.path("frames/f%03d.png"), n++)
        FileOutputStream(name).use { b.compress(Bitmap.CompressFormat.PNG, 100, it) }
        b.recycle()
    }

    private fun call(a: MushafReaderActivity, name: String) {
        val m = a.javaClass.getDeclaredMethod(name)
        m.isAccessible = true
        m.invoke(a)
        shadowOf(Looper.getMainLooper()).idle()
    }

    @Test
    fun closingTheDrawerKeepsItRunning() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        Prefs.init(context); Prefs.language = "ar"; Prefs.theme = AppTheme.WHITE
        Prefs.mushafAutoTurn = 0 // الزرار هو اللي بيشغّل
        val intent = Intent(context, MushafReaderActivity::class.java).putExtra(MushafReaderActivity.EXTRA_PAGE, 1)
        val a = Robolectric.buildActivity(MushafReaderActivity::class.java, intent).setup().get()
        shadowOf(Looper.getMainLooper()).idle()
        val root = a.window.decorView
        root.measure(
            View.MeasureSpec.makeMeasureSpec(540, View.MeasureSpec.EXACTLY),
            View.MeasureSpec.makeMeasureSpec(1080, View.MeasureSpec.EXACTLY)
        )
        root.layout(0, 0, 540, 1080)
        shadowOf(Looper.getMainLooper()).idle()
        val scroll = a.findViewById<ScrollView>(R.id.pageScroll)

        val button = a.findViewById<android.widget.TextView>(R.id.btnAutoScroll)
        assertEquals("the button starts as play", "\u25B6", button.text.toString())
        button.performClick()
        shadowOf(Looper.getMainLooper()).idle()
        assertEquals("the button shows pause while it runs", "\u23F8", button.text.toString())
        repeat(32) { frame(root); shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(125)) }
        val before = scroll.scrollY
        println("PROBE running before drawer: " + before)
        assertTrue("it was moving before the drawer", before > 40)

        call(a, "openDrawer")
        repeat(8) { frame(root); shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(125)) }
        val inDrawer = scroll.scrollY
        println("PROBE while drawer open: " + inDrawer)

        call(a, "closeDrawer")
        repeat(40) { frame(root); shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(125)) }
        val after = scroll.scrollY
        println("PROBE after closing the drawer: " + after)
        assertTrue("the drawer did not reset the reading place: " + inDrawer + " vs " + before, inDrawer >= before)
        assertTrue("it keeps running after the drawer closes: " + after, after > inDrawer + 60)
        assertEquals("the button still says pause after the drawer", "\u23F8", button.text.toString())

        // وزرار الإيقاف بيرجّعه: الحركة تقف والمكان يثبت
        button.performClick()
        shadowOf(Looper.getMainLooper()).idle()
        assertEquals("the button goes back to play", "\u25B6", button.text.toString())
        val stopped = scroll.scrollY
        shadowOf(Looper.getMainLooper()).idleFor(Duration.ofSeconds(3))
        assertEquals("nothing moves after the stop", stopped, scroll.scrollY)
    }
}
