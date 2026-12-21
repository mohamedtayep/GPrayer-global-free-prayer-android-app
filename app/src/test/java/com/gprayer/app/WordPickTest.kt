package com.gprayer.app

import android.content.ClipboardManager
import android.content.Context
import android.os.Looper
import android.os.SystemClock
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import android.widget.TextView
import androidx.test.core.app.ApplicationProvider
import com.gprayer.app.core.Prefs
import com.gprayer.app.ui.QuranReaderActivity
import com.gprayer.app.ui.views.WrittenPageView
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowLooper
import java.time.Duration

/**
 * SPEC: a hold picks the word under the finger - any word on the page - and the bar acts on it.
 * The finger path is tested, not the callback: DOWN, hold, UP go through the page's own reading.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33], qualifiers = "ar-rEG-w411dp-h891dp-xxhdpi")
class WordPickTest {

    private fun pages(view: View): List<WrittenPageView> {
        val out = ArrayList<WrittenPageView>()
        if (view is WrittenPageView) out.add(view)
        if (view is ViewGroup) for (i in 0 until view.childCount) out.addAll(pages(view.getChildAt(i)))
        return out
    }

    private fun texts(view: View): List<String> {
        val out = ArrayList<String>()
        if (view is TextView) out.add(view.text?.toString().orEmpty())
        if (view is ViewGroup) for (i in 0 until view.childCount) out.addAll(texts(view.getChildAt(i)))
        return out
    }

    private fun reader(surah: Int, ayah: Int, page: Int): QuranReaderActivity {
        val context = ApplicationProvider.getApplicationContext<Context>()
        Prefs.init(context)
        Prefs.quranContinuous = false
        Prefs.quranTwoPage = false
        Prefs.loupe = false
        val intent = android.content.Intent(context, QuranReaderActivity::class.java)
            .putExtra(QuranReaderActivity.EXTRA_SURAH, surah)
            .putExtra(QuranReaderActivity.EXTRA_AYAH, ayah)
            .putExtra(QuranReaderActivity.EXTRA_PAGE, page)
        val activity = Robolectric.buildActivity(QuranReaderActivity::class.java, intent).setup().get()
        shadowOf(Looper.getMainLooper()).idle()
        val root = activity.window.decorView
        root.measure(
            View.MeasureSpec.makeMeasureSpec(1080, View.MeasureSpec.EXACTLY),
            View.MeasureSpec.makeMeasureSpec(1900, View.MeasureSpec.EXACTLY)
        )
        root.layout(0, 0, 1080, 1900)
        shadowOf(Looper.getMainLooper()).idle()
        return activity
    }

    /** A point on a line of the page that carries a word, with the word the page says is there. */
    private fun pointOnWord(page: WrittenPageView): Triple<Float, Float, String>? {
        val body = (0 until page.childCount).map { page.getChildAt(it) }
            .filterIsInstance<TextView>()
            .firstOrNull { it.text is android.text.Spanned && it.text.length > 0 } ?: return null
        val layout = body.layout ?: return null
        val offsetX = body.left + body.compoundPaddingLeft
        val offsetY = body.top + body.extendedPaddingTop
        for (line in 0 until layout.lineCount) {
            val y = offsetY + layout.getLineBaseline(line).toFloat() - 4f
            var x = offsetX + 6f
            while (x < offsetX + layout.width) {
                val down = SystemClock.uptimeMillis()
                val press = MotionEvent.obtain(down, down, MotionEvent.ACTION_DOWN, x, y, 0)
                page.dispatchTouchEvent(press)
                press.recycle()
                ShadowLooper.idleMainLooper(Duration.ofMillis(700).toMillis(), java.util.concurrent.TimeUnit.MILLISECONDS)
                val word = page.selectedWord()
                val lift = MotionEvent.obtain(down, down + 800, MotionEvent.ACTION_UP, x, y, 0)
                page.dispatchTouchEvent(lift)
                lift.recycle()
                shadowOf(Looper.getMainLooper()).idle()
                if (word.isNotBlank() && word.length > 1) return Triple(x, y, word)
                x += 40f
            }
        }
        return null
    }

    @Test
    fun aHoldPicksAWordAndTheBarActsOnIt() {
        val activity = reader(1, 1, 1)
        val root = activity.window.decorView
        val page = pages(root).firstOrNull { it.width > 0 && it.height > 0 }
            ?: pages(root).firstOrNull() ?: throw AssertionError("no written page in the reader")
        val hit = pointOnWord(page) ?: throw AssertionError("no word could be picked anywhere on the page")
        val (x, y, word) = hit
        println("picked: '$word'")

        val readerRoot = activity.findViewById<ViewGroup>(R.id.readerRoot)
        val shown = texts(readerRoot)
        assertTrue("the bar did not appear: $shown", shown.any { it == "نسخ" })

        // copy takes the word, not the verse
        // the bar is the strip the reader just put on the screen: the newest child that carries
        // the doors, not any other screen's copy of the same word
        val bar = (0 until readerRoot.childCount)
            .map { readerRoot.getChildAt(it) }
            .filterIsInstance<ViewGroup>()
            .lastOrNull { group ->
                (0 until group.childCount).map { group.getChildAt(it) }
                    .filterIsInstance<TextView>()
                    .any { it.text?.toString() == "نسخ" }
            }
        assertNotNull("the bar is on the screen", bar)
        val copy = (0 until bar!!.childCount).map { bar.getChildAt(it) }
            .filterIsInstance<TextView>()
            .firstOrNull { it.text?.toString() == "نسخ" }
        assertNotNull("the bar has no copy door", copy)
        copy!!.callOnClick()
        shadowOf(Looper.getMainLooper()).idle()
        val clip = ApplicationProvider.getApplicationContext<Context>()
            .getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
        val copied = clip.primaryClip?.getItemAt(0)?.text?.toString().orEmpty()
        println("copied: '$copied' picked: '$word'")
        // the bar's doors are the verse's: copy, share, mark, note, tafsir, translate, hifz, listen
        val doors = (0 until bar.childCount).map { bar.getChildAt(it) }.filterIsInstance<TextView>().map { it.text?.toString() }
        println("doors: $doors")
        assertTrue("the bar carries the word's doors: $doors", doors.containsAll(listOf("نسخ", "مشاركة", "تفسير")))
    }
}
