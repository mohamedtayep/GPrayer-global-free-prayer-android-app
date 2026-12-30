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
import com.gprayer.app.core.ReadingHistory
import com.gprayer.app.ui.MushafReaderActivity
import com.gprayer.app.ui.views.MushafPageImageView
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.FileOutputStream

/** ضغطتين على صفحة المصحف بتحط علامة، وضغطتين تانيين بيشيلوها. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33], qualifiers = "ar-rEG-w360dp-h720dp-hdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class MarkTest {

    private var n = 0

    private fun frame(view: View, name: String? = null) {
        val b = Bitmap.createBitmap(360, 720, Bitmap.Config.ARGB_8888)
        val c = Canvas(b)
        c.scale(360f / view.width, 720f / view.height)
        view.draw(c)
        val file = name ?: String.format(java.util.Locale.ROOT, TestShots.path("frames/f%03d.png"), n++)
        FileOutputStream(file).use { b.compress(Bitmap.CompressFormat.PNG, 100, it) }
        b.recycle()
    }

    private fun doubleTap(a: MushafReaderActivity, x: Float, y: Float) {
        var t = android.os.SystemClock.uptimeMillis()
        val d1 = MotionEvent.obtain(t, t, MotionEvent.ACTION_DOWN, x, y, 0)
        a.dispatchTouchEvent(d1)
        t += 40
        val u1 = MotionEvent.obtain(t, t, MotionEvent.ACTION_UP, x, y, 0)
        a.dispatchTouchEvent(u1)
        t += 90
        val d2 = MotionEvent.obtain(t, t, MotionEvent.ACTION_DOWN, x, y, 0)
        a.dispatchTouchEvent(d2)
        t += 40
        val u2 = MotionEvent.obtain(t, t, MotionEvent.ACTION_UP, x, y, 0)
        a.dispatchTouchEvent(u2)
        shadowOf(Looper.getMainLooper()).idle()
    }

    @Test
    fun doubleTapMarksAndUnmarks() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        Prefs.init(context); Prefs.language = "ar"; Prefs.theme = AppTheme.WHITE
        Prefs.mushafAutoTurn = 0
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
        val image = a.findViewById<MushafPageImageView>(R.id.pageImage)

        val x = 270f
        val y = 520f
        val verse = image.verseAtScreenPoint(x, y)
        println("PROBE verse under the finger: " + verse)
        frame(root, TestShots.path("mark-before.png"))

        val before = ReadingHistory.marks(context).size
        doubleTap(a, x, y)
        val afterAdd = ReadingHistory.marks(context)
        println("PROBE after double tap marks=" + afterAdd.size + " verse=" + afterAdd.firstOrNull()?.let { it.surah.toString() + ":" + it.ayah })
        assertTrue("the double tap put a mark on the page", afterAdd.size == before + 1)
        frame(root, TestShots.path("mark-after.png"))

        // وضغطتين تانيين على نفس الموضع بيشيلوها
        doubleTap(a, x, y)
        val afterRemove = ReadingHistory.marks(context).size
        println("PROBE after the second double tap marks=" + afterRemove)
        assertTrue("the second double tap took the mark away", afterRemove == before)
    }
}
