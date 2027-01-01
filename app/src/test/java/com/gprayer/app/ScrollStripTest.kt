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

/** الصفحة بحجمها الكامل، والمحتوى بيطلع لفوق حركة مستمرة. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33], qualifiers = "ar-rEG-w360dp-h720dp-hdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class ScrollStripTest {

    private fun shot(view: View, name: String) {
        val b = Bitmap.createBitmap(540, 1080, Bitmap.Config.ARGB_8888)
        view.draw(Canvas(b))
        FileOutputStream(TestShots.path("$name.png")).use { b.compress(Bitmap.CompressFormat.PNG, 100, it) }
        b.recycle()
    }

    @Test
    fun thePageMovesUpAtItsOwnSize() {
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
        val next = a.findViewById<MushafPageImageView>(R.id.pageNext)
        println("PROBE page w=" + image.width + " h=" + image.height + " window=" + scroll.height + " next=" + next.visibility)
        assertEquals("the page is still the full screen width", 540, image.width)
        assertTrue("the page is not cut: it keeps its own height", image.height >= 1000)

        shot(root, "strip-0s")
        val at0 = scroll.scrollY
        shadowOf(Looper.getMainLooper()).idleFor(Duration.ofSeconds(5)); shot(root, "strip-5s")
        val at5 = scroll.scrollY
        shadowOf(Looper.getMainLooper()).idleFor(Duration.ofSeconds(5)); shot(root, "strip-10s")
        val at10 = scroll.scrollY
        shadowOf(Looper.getMainLooper()).idleFor(Duration.ofSeconds(5)); shot(root, "strip-15s")
        val at15 = scroll.scrollY
        println("PROBE offsets " + at0 + " " + at5 + " " + at10 + " " + at15)
        assertEquals("same page at 0", 2, image.page)
        assertTrue("it moves at 5s: " + at5, at5 > at0 + 80)
        assertTrue("it moves at 10s: " + at10, at10 > at5 + 80)
        assertTrue("it moves at 15s: " + at15, at15 > at10 + 80)

        // the page turns on its own when the strip reaches the next page, and keeps moving
        shadowOf(Looper.getMainLooper()).idleFor(Duration.ofSeconds(25))
        println("PROBE after a page: page=" + image.page + " scrollY=" + scroll.scrollY)
        assertEquals("the next page took its place", 3, image.page)
        assertTrue("it kept moving inside the new page", scroll.scrollY > 0)
    }
}
