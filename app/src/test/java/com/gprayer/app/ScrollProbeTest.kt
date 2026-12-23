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

/** التمرير الرأسي: نفس الصفحة، والمحتوى بينزل لتحت شوية كل شوية. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33], qualifiers = "ar-rEG-w360dp-h720dp-hdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class ScrollProbeTest {

    private fun shot(view: View, name: String) {
        val b = Bitmap.createBitmap(540, 1080, Bitmap.Config.ARGB_8888)
        view.draw(Canvas(b))
        FileOutputStream("/downloads/$name.png").use { b.compress(Bitmap.CompressFormat.PNG, 100, it) }
        b.recycle()
    }

    @Test
    fun thePageDriftsDownInsideItself() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        Prefs.init(context); Prefs.language = "ar"; Prefs.theme = AppTheme.WHITE
        Prefs.mushafAutoTurn = 3 // 35 seconds a page
        val intent = Intent(context, MushafReaderActivity::class.java).putExtra(MushafReaderActivity.EXTRA_PAGE, 2)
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
        val image = a.findViewById<MushafPageImageView>(R.id.pageImage)
        val reach = scroll.getChildAt(0).height - scroll.height
        println("PROBE page=" + image.height + " window=" + scroll.height + " reach=" + reach)
        assertTrue("the page is taller than its window, so it can move", reach > 100)

        shot(root, "scroll-0s")
        val at0 = scroll.scrollY
        shadowOf(Looper.getMainLooper()).idleFor(Duration.ofSeconds(5)); shot(root, "scroll-5s")
        val at5 = scroll.scrollY
        shadowOf(Looper.getMainLooper()).idleFor(Duration.ofSeconds(5)); shot(root, "scroll-10s")
        val at10 = scroll.scrollY
        shadowOf(Looper.getMainLooper()).idleFor(Duration.ofSeconds(5)); shot(root, "scroll-15s")
        val at15 = scroll.scrollY
        println("PROBE offsets " + at0 + " " + at5 + " " + at10 + " " + at15)

        assertEquals("still the same page at 15 seconds", 2, image.page)
        assertTrue("it moves at 5s: " + at5, at5 > at0 + 10)
        assertTrue("it moves more at 10s: " + at10, at10 > at5 + 10)
        assertTrue("it moves more at 15s: " + at15, at15 > at10 + 10)
        assertTrue("it is still inside the page at 15s", at15 <= reach)

        // a tap stops it, and it stays where it is
        val down = android.view.MotionEvent.obtain(0, 0, android.view.MotionEvent.ACTION_DOWN, 270f, 500f, 0)
        val up = android.view.MotionEvent.obtain(0, 60, android.view.MotionEvent.ACTION_UP, 272f, 502f, 0)
        a.dispatchTouchEvent(down); a.dispatchTouchEvent(up)
        val stopped = scroll.scrollY
        shadowOf(Looper.getMainLooper()).idleFor(Duration.ofSeconds(8))
        assertEquals("a tap stops the drift", stopped, scroll.scrollY)
        // turning it back on continues from the same place, not from the top
        val resume = a.javaClass.getDeclaredMethod("scheduleAutoTurn")
        resume.isAccessible = true
        resume.invoke(a)
        shadowOf(Looper.getMainLooper()).idleFor(Duration.ofSeconds(5))
        println("PROBE resumed from " + stopped + " to " + scroll.scrollY)
        assertTrue("it continues from where it stopped", scroll.scrollY > stopped)
    }
}
