package com.gprayer.app

import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Canvas
import android.os.Looper
import android.view.MotionEvent
import android.view.View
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

/** The scrolling runs on its own (no recitation), and the swipe follows the interface language. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33], qualifiers = "ar-rEG-w360dp-h720dp-hdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class AutoScrollTest {

    private fun shot(view: View, name: String) {
        val bitmap = Bitmap.createBitmap(540, 1080, Bitmap.Config.ARGB_8888)
        view.draw(Canvas(bitmap))
        FileOutputStream("/downloads/$name.png").use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
        bitmap.recycle()
    }

    private fun reader(page: Int): MushafReaderActivity {
        val context = ApplicationProvider.getApplicationContext<Context>()
        Prefs.init(context)
        Prefs.language = "ar"
        Prefs.theme = AppTheme.WHITE
        val intent = Intent(context, MushafReaderActivity::class.java)
            .putExtra(MushafReaderActivity.EXTRA_PAGE, page)
        val a = Robolectric.buildActivity(MushafReaderActivity::class.java, intent).setup().get()
        shadowOf(Looper.getMainLooper()).idle()
        val root = a.window.decorView
        root.measure(
            View.MeasureSpec.makeMeasureSpec(540, View.MeasureSpec.EXACTLY),
            View.MeasureSpec.makeMeasureSpec(1080, View.MeasureSpec.EXACTLY)
        )
        root.layout(0, 0, 540, 1080)
        shadowOf(Looper.getMainLooper()).idle()
        return a
    }

    @Test
    fun thePagesTurnOnTheirOwnWithoutAnyAudio() {
        Prefs.init(ApplicationProvider.getApplicationContext())
        Prefs.mushafAutoTurn = 3 // 35 seconds a page
        val a = reader(2)
        val image = a.findViewById<MushafPageImageView>(R.id.pageImage)
        assertEquals(2, image.page)
        shot(a.window.decorView, "auto-0")
        // no recitation is running: only the clock moves
        shadowOf(Looper.getMainLooper()).idleFor(Duration.ofSeconds(12))
        shot(a.window.decorView, "auto-12s")
        shadowOf(Looper.getMainLooper()).idleFor(Duration.ofSeconds(12))
        shot(a.window.decorView, "auto-24s")
        shadowOf(Looper.getMainLooper()).idleFor(Duration.ofSeconds(14))
        assertEquals("after 35 seconds the page has turned", 3, image.page)
        shot(a.window.decorView, "auto-38s")
        // one tap stops it
        val down = MotionEvent.obtain(0, 0, MotionEvent.ACTION_DOWN, 270f, 500f, 0)
        val up = MotionEvent.obtain(0, 60, MotionEvent.ACTION_UP, 272f, 502f, 0)
        a.dispatchTouchEvent(down)
        a.dispatchTouchEvent(up)
        shadowOf(Looper.getMainLooper()).idleFor(Duration.ofSeconds(80))
        assertEquals("a tap stops the scrolling", 3, image.page)
    }

    @Test
    fun theSwipeFollowsTheLanguage() {
        val a = reader(2)
        val image = a.findViewById<MushafPageImageView>(R.id.pageImage)
        // Arabic: a swipe from left to right goes forward
        val down = MotionEvent.obtain(0, 0, MotionEvent.ACTION_DOWN, 100f, 500f, 0)
        val up = MotionEvent.obtain(0, 100, MotionEvent.ACTION_UP, 460f, 505f, 0)
        a.dispatchTouchEvent(down)
        a.dispatchTouchEvent(up)
        shadowOf(Looper.getMainLooper()).idle()
        assertEquals(3, image.page)
        assertTrue(Prefs.mushafAutoTurn == 3)
    }
}
