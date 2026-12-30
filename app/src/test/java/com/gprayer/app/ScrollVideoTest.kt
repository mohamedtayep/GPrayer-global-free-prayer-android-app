package com.gprayer.app

import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Canvas
import android.os.Looper
import android.view.MotionEvent
import android.view.View
import android.widget.ScrollView
import androidx.test.core.app.ApplicationProvider
import com.gprayer.app.core.AppTheme
import com.gprayer.app.core.Prefs
import com.gprayer.app.ui.MushafReaderActivity
import com.gprayer.app.ui.views.MushafPageImageView
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.FileOutputStream
import java.time.Duration

/** إطارات متتابعة من نفس التشغيل، بتتجمع mp4 بره. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33], qualifiers = "ar-rEG-w360dp-h720dp-hdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class ScrollVideoTest {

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

    @Test
    fun theScrollAsItHappens() {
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

        // نقرب من آخر الصفحة الأول (بدون تصوير) عشان الفيديو يوري التسليم من صفحة للي بعدها
        shadowOf(Looper.getMainLooper()).idleFor(Duration.ofSeconds(30))
        println("PROBE start page=" + image.page + " scrollY=" + scroll.scrollY)
        for (i in 0 until 48) {
            frame(root)
            shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(125))
        }
        println("PROBE after scroll page=" + image.page + " scrollY=" + scroll.scrollY)

        // وبعدها التقليب بالسحب الأفقي زي الأول
        val down = MotionEvent.obtain(0, 0, MotionEvent.ACTION_DOWN, 100f, 500f, 0)
        a.dispatchTouchEvent(down)
        for (i in 1..6) {
            val mv = MotionEvent.obtain(0, i * 16L, MotionEvent.ACTION_MOVE, 100f + i * 60f, 500f, 0)
            a.dispatchTouchEvent(mv)
            frame(root)
        }
        val up = MotionEvent.obtain(0, 120, MotionEvent.ACTION_UP, 460f, 505f, 0)
        a.dispatchTouchEvent(up)
        shadowOf(Looper.getMainLooper()).idle()
        for (i in 0 until 8) {
            frame(root)
            shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(125))
        }
        println("PROBE after swipe page=" + image.page)
    }
}
