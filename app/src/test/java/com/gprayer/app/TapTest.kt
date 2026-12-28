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
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.FileOutputStream

/** لمسة = شيت الآية، ضغطتين = علامة، والتظليل بيرسم. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33], qualifiers = "ar-rEG-w360dp-h720dp-hdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class TapTest {

    private fun shot(view: View, name: String) {
        val b = Bitmap.createBitmap(540, 1080, Bitmap.Config.ARGB_8888)
        view.draw(Canvas(b))
        FileOutputStream("/downloads/$name.png").use { b.compress(Bitmap.CompressFormat.PNG, 100, it) }
        b.recycle()
    }

    private fun reader(): MushafReaderActivity {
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
        return a
    }

    private fun tap(a: MushafReaderActivity, x: Float, y: Float) {
        val t = android.os.SystemClock.uptimeMillis()
        a.dispatchTouchEvent(MotionEvent.obtain(t, t, MotionEvent.ACTION_DOWN, x, y, 0))
        a.dispatchTouchEvent(MotionEvent.obtain(t, t + 50, MotionEvent.ACTION_UP, x, y, 0))
        shadowOf(Looper.getMainLooper()).idleFor(java.time.Duration.ofMillis(700))
    }

    @Test
    fun aSingleTapOpensTheSheetAndTheHighlightDraws() {
        val a = reader()
        val image = a.findViewById<MushafPageImageView>(R.id.pageImage)
        val root = a.window.decorView

        // التظليل: نفس الصفحة قبل وبعد — لازم البكسل يتغيّر
        shot(root, "tap-no-highlight")
        image.highlight = "2:5"
        shadowOf(Looper.getMainLooper()).idle()
        shot(root, "tap-with-highlight")
        val before = Bitmap.createBitmap(540, 1080, Bitmap.Config.ARGB_8888)
        val after = Bitmap.createBitmap(540, 1080, Bitmap.Config.ARGB_8888)
        image.highlight = null
        shadowOf(Looper.getMainLooper()).idle()
        image.draw(Canvas(before))
        image.highlight = "2:5"
        shadowOf(Looper.getMainLooper()).idle()
        image.draw(Canvas(after))
        var diff = 0
        for (y in 0 until 1080 step 4) for (x in 0 until 540 step 4) {
            if (before.getPixel(x, y) != after.getPixel(x, y)) diff++
        }
        println("PROBE highlight pixels changed: " + diff)
        assertTrue("the highlight really paints on the page", diff > 50)

        // اللمسة المفردة: شيت الآية لازم يظهر — على آية حقيقية
        var hit: Pair<Float, Float>? = null
        outer@ for (yy in 300..900 step 20) for (xx in 60..480 step 20) {
            if (image.verseAtScreenPoint(xx.toFloat(), yy.toFloat()) != null) { hit = xx.toFloat() to yy.toFloat(); break@outer }
        }
        println("PROBE verse point: " + hit + " verse=" + hit?.let { image.verseAtScreenPoint(it.first, it.second) })
        val (hx, hy) = hit ?: throw AssertionError("no verse found on the page")
        tap(a, hx, hy)
        val dialog = org.robolectric.shadows.ShadowDialog.getLatestDialog()
        println("PROBE sheet showing: " + (dialog?.isShowing == true))
        assertNotNull("a single tap opens the ayah sheet", dialog)
        assertTrue("the sheet is on the screen", dialog!!.isShowing)
        shot(dialog.window!!.decorView, "tap-sheet")
    }

    @Test
    fun aDoubleTapStillMarks() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val a = reader()
        val before = ReadingHistory.marks(context).size
        val t = android.os.SystemClock.uptimeMillis()
        a.dispatchTouchEvent(MotionEvent.obtain(t, t, MotionEvent.ACTION_DOWN, 270f, 520f, 0))
        a.dispatchTouchEvent(MotionEvent.obtain(t, t + 40, MotionEvent.ACTION_UP, 270f, 520f, 0))
        a.dispatchTouchEvent(MotionEvent.obtain(t, t + 120, MotionEvent.ACTION_DOWN, 270f, 520f, 0))
        a.dispatchTouchEvent(MotionEvent.obtain(t, t + 160, MotionEvent.ACTION_UP, 270f, 520f, 0))
        shadowOf(Looper.getMainLooper()).idleFor(java.time.Duration.ofMillis(700))
        println("PROBE marks before=" + before + " after=" + ReadingHistory.marks(context).size)
        assertTrue("the double tap marked the page", ReadingHistory.marks(context).size == before + 1)
    }

    @Test
    fun theRecitationNeverStopsOnItsOwn() {
        val a = reader()
        println("PROBE next surahs 1->" + a.nextSurahAfter(1) + " 2->" + a.nextSurahAfter(2) + " 113->" + a.nextSurahAfter(113) + " 114->" + a.nextSurahAfter(114))
        org.junit.Assert.assertEquals(2, a.nextSurahAfter(1))
        org.junit.Assert.assertEquals(3, a.nextSurahAfter(2))
        org.junit.Assert.assertEquals(114, a.nextSurahAfter(113))
        org.junit.Assert.assertEquals("the end of the mushaf stops: no wrap to the Fatiha", 0, a.nextSurahAfter(114))
    }

    @Test
    fun theNextSurahStartsOnItsOwn() {
        val a = reader()
        // الحالة اللي على الجهاز: المستخدم طالب تشغيل والسورة خلصت
        val f = a.javaClass.getDeclaredField("recitationWanted")
        f.isAccessible = true
        f.setBoolean(a, true)
        val image = a.findViewById<MushafPageImageView>(R.id.pageImage)
        val before = image.page
        runCatching { a.onSurahFinished() } // الصوت نفسه مش متاح في الاختبار
        shadowOf(Looper.getMainLooper()).idle()
        val expected = com.gprayer.app.core.QuranPages.pageOf(
            ApplicationProvider.getApplicationContext(), 3, 1
        )
        println("PROBE after finishing surah: page " + before + " -> " + image.page + " expected " + expected + " highlight=" + image.highlight)
        org.junit.Assert.assertEquals("the page moved to the next surah", expected, image.page)
        org.junit.Assert.assertEquals("the highlight follows the new surah", "3:1", image.highlight)
    }

    @Test
    fun itWalksForwardOneSurahAtATime() {
        val a = reader()
        val f = a.javaClass.getDeclaredField("recitationWanted")
        f.isAccessible = true
        f.setBoolean(a, true)
        val image = a.findViewById<MushafPageImageView>(R.id.pageImage)
        val seen = mutableListOf<String>()
        repeat(3) {
            runCatching { a.onSurahFinished() }
            shadowOf(Looper.getMainLooper()).idle()
            seen.add(image.highlight ?: "none")
        }
        println("PROBE walk: " + seen)
        org.junit.Assert.assertEquals("it walks forward, never back to the same surah", listOf("3:1", "4:1", "5:1"), seen)
    }
}
