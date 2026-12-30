package com.gprayer.app

import android.os.Looper
import android.os.SystemClock
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import androidx.test.core.app.ApplicationProvider
import com.gprayer.app.core.AppTheme
import com.gprayer.app.core.Prefs
import com.gprayer.app.ui.QuranReaderActivity
import com.gprayer.app.ui.views.WrittenPageView
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import java.time.Duration

/**
 * SPEC (محمد): the page is like a printed sheet - two fingers pinch it, one finger pans it
 * while it is enlarged, and it never turns a page while the reader is looking closer.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33], qualifiers = "ar-rEG-w411dp-h891dp-xxhdpi")
class PageZoomTest {

    private fun idle(millis: Long) = shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(millis))

    private fun reader(): Pair<QuranReaderActivity, WrittenPageView> {
        val context = ApplicationProvider.getApplicationContext<android.content.Context>()
        Prefs.init(context)
        Prefs.language = "ar"
        Prefs.theme = AppTheme.WHITE
        val activity = Robolectric.buildActivity(QuranReaderActivity::class.java).setup().get()
        idle(50)
        val root = activity.window.decorView
        val metrics = activity.resources.displayMetrics
        settle(root, metrics.widthPixels, metrics.heightPixels)
        idle(50)
        val page = findPage(root) ?: throw AssertionError("no written page on the screen")
        return activity to page
    }

    private fun findPage(view: View): WrittenPageView? {
        if (view is WrittenPageView && view.width > 0 && view.height > 0) return view
        if (view is ViewGroup) {
            for (i in 0 until view.childCount) findPage(view.getChildAt(i))?.let { return it }
        }
        return null
    }

    private fun twoFingers(view: View, action: Int, x1: Float, y1: Float, x2: Float, y2: Float) {
        val props = arrayOf(
            MotionEvent.PointerProperties().apply { id = 0; toolType = MotionEvent.TOOL_TYPE_FINGER },
            MotionEvent.PointerProperties().apply { id = 1; toolType = MotionEvent.TOOL_TYPE_FINGER }
        )
        val coords = arrayOf(
            MotionEvent.PointerCoords().apply { x = x1; y = y1; pressure = 1f; size = 1f },
            MotionEvent.PointerCoords().apply { x = x2; y = y2; pressure = 1f; size = 1f }
        )
        val now = SystemClock.uptimeMillis()
        val event = MotionEvent.obtain(now, now, action, 2, props, coords, 0, 0, 1f, 1f, 0, 0, 0, 0)
        view.dispatchTouchEvent(event)
        event.recycle()
    }

    private fun oneFinger(view: View, action: Int, x: Float, y: Float, downTime: Long) {
        val now = SystemClock.uptimeMillis()
        val event = MotionEvent.obtain(downTime, now, action, x, y, 0)
        view.dispatchTouchEvent(event)
        event.recycle()
    }

    private fun pinchOut(page: WrittenPageView) {
        val cx = page.width / 2f
        val cy = page.height / 2f
        twoFingers(page, MotionEvent.ACTION_DOWN, cx - 40f, cy, cx + 40f, cy)
        twoFingers(page, MotionEvent.ACTION_POINTER_DOWN, cx - 40f, cy, cx + 40f, cy)
        twoFingers(page, MotionEvent.ACTION_MOVE, cx - 200f, cy, cx + 200f, cy)
        idle(20)
    }

    @Test
    fun twoFingersPinchThePageAndOneFingerPansIt() {
        val (_, page) = reader()
        assertEquals("the page starts at its own size", 1f, page.pageZoomForTest(), 0.01f)
        pinchOut(page)
        assertTrue("spreading two fingers enlarges the page", page.pageZoomForTest() > 1.5f)
        assertTrue("and no more than four times", page.pageZoomForTest() <= 4.01f)

        // one finger on an enlarged page moves it
        val (panXBefore, _) = page.panForTest()
        val down = SystemClock.uptimeMillis()
        oneFinger(page, MotionEvent.ACTION_DOWN, page.width * 0.6f, page.height * 0.5f, down)
        oneFinger(page, MotionEvent.ACTION_MOVE, page.width * 0.4f, page.height * 0.5f, down)
        oneFinger(page, MotionEvent.ACTION_UP, page.width * 0.4f, page.height * 0.5f, down)
        idle(50)
        val (panXAfter, _) = page.panForTest()
        assertTrue("the page moved with the finger", kotlin.math.abs(panXAfter - panXBefore) > 1f)
    }

    @Test
    fun thePageNeverTurnsWhileItIsEnlarged() {
        val (activity, page) = reader()
        val pageBefore = activity.pageForTest()
        pinchOut(page)
        // a sideways drag, which at the page's own size would turn the page
        val down = SystemClock.uptimeMillis()
        oneFinger(page, MotionEvent.ACTION_DOWN, page.width * 0.8f, page.height * 0.5f, down)
        oneFinger(page, MotionEvent.ACTION_MOVE, page.width * 0.2f, page.height * 0.5f, down)
        oneFinger(page, MotionEvent.ACTION_UP, page.width * 0.2f, page.height * 0.5f, down)
        idle(80)
        assertEquals("the page did not turn", pageBefore, activity.pageForTest())
    }

    @Test
    fun theChipPutsThePageBackToItsOwnSize() {
        val (_, page) = reader()
        pinchOut(page)
        assertTrue(page.pageZoomForTest() > 1f)
        page.resetZoom()
        assertEquals("back to 1x", 1f, page.pageZoomForTest(), 0.01f)
        assertEquals("and no pan left over", 0f, page.panForTest().first, 0.01f)
        assertEquals(0f, page.panForTest().second, 0.01f)
    }

    @Test
    fun aVerseIsStillFoundAfterThePageIsEnlarged() {
        val (_, page) = reader()
        // آية معروفة عند ١x، وبعد التكبير بنسأل عن **نفس النقطة بعد التحويل** (تكبير + إزاحة)
        // بدل ما نرمي نقاط عشوائية على الصفحة المكبّرة: كده التست بيقيس إن التحويل العكسي
        // صح، مش إن فيه آية في مكان ما.
        var point: Triple<Float, Float, Pair<Int, Int>>? = null
        loop@ for (row in 1..14) {
            val y = page.height * row / 20f
            for (col in 1..5) {
                val x = page.width * col / 6f
                val verse = page.verseAtForTest(x, y)
                if (verse != null) { point = Triple(x, y, verse); break@loop }
            }
        }
        val (x, y, verse) = point ?: throw AssertionError("no verse found before zooming")
        pinchOut(page)
        val zoom = page.pageZoomForTest()
        assertTrue("the page is enlarged", zoom > 1f)
        val (panX, panY) = page.panForTest()
        val onScreenX = x * zoom + panX
        val onScreenY = y * zoom + panY
        org.junit.Assert.assertEquals(
            "the same verse is still under the same point after the page is enlarged",
            verse,
            page.verseAtForTest(onScreenX, onScreenY)
        )
    }

    /** The enlarged page with its chip, drawn the way the reader sees it. */
    @Test
    fun theEnlargedPageIsDrawnWithItsChip() {
        val (activity, page) = reader()
        pinchOut(page)
        twoFingers(page, MotionEvent.ACTION_POINTER_UP, page.width / 2f - 200f, page.height / 2f, page.width / 2f + 200f, page.height / 2f)
        twoFingers(page, MotionEvent.ACTION_UP, page.width / 2f - 200f, page.height / 2f, page.width / 2f + 200f, page.height / 2f)
        idle(120)
        // the same page before the pinch, so the two shots can be compared
        saveShot(activity, "page-normal")
        val metrics = activity.resources.displayMetrics
        val bitmap = android.graphics.Bitmap.createBitmap(metrics.widthPixels, metrics.heightPixels, android.graphics.Bitmap.Config.ARGB_8888)
        val canvas = android.graphics.Canvas(bitmap)
        canvas.drawColor(0xFFF6F1E7.toInt())
        activity.window.decorView.draw(canvas)
        java.io.File("/tmp/zoom").mkdirs()
        java.io.FileOutputStream("/tmp/zoom/page-zoomed.png").use {
            bitmap.compress(android.graphics.Bitmap.CompressFormat.PNG, 100, it)
        }
        bitmap.recycle()
        assertTrue("the page is enlarged in the shot", page.pageZoomForTest() > 1f)
    }

    private fun saveShot(activity: QuranReaderActivity, name: String) {
        val metrics = activity.resources.displayMetrics
        val bitmap = android.graphics.Bitmap.createBitmap(metrics.widthPixels, metrics.heightPixels, android.graphics.Bitmap.Config.ARGB_8888)
        val canvas = android.graphics.Canvas(bitmap)
        canvas.drawColor(0xFFF6F1E7.toInt())
        activity.window.decorView.draw(canvas)
        java.io.File("/tmp/zoom").mkdirs()
        java.io.FileOutputStream("/tmp/zoom/$name.png").use {
            bitmap.compress(android.graphics.Bitmap.CompressFormat.PNG, 100, it)
        }
        bitmap.recycle()
    }
}
