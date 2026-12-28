package com.gprayer.app

import android.content.Context
import android.os.Looper
import android.os.SystemClock
import android.text.Spanned
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import android.widget.TextView
import androidx.test.core.app.ApplicationProvider
import com.gprayer.app.core.Prefs
import com.gprayer.app.ui.QuranReaderActivity
import com.gprayer.app.ui.views.WrittenPageView
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowLooper
import java.time.Duration

/** تشخيص: ليه تحديد الكلمة مش بيمسك كلمة في بيئة الاختبار. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33], qualifiers = "ar-rEG-w411dp-h891dp-xxhdpi")
class WordPickDiagTest {

    private fun pages(view: View): List<WrittenPageView> {
        val out = ArrayList<WrittenPageView>()
        if (view is WrittenPageView) out.add(view)
        if (view is ViewGroup) for (i in 0 until view.childCount) out.addAll(pages(view.getChildAt(i)))
        return out
    }

    @Test
    fun diagnose() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        Prefs.init(context)
        Prefs.quranContinuous = false
        Prefs.quranTwoPage = false
        val intent = android.content.Intent(context, QuranReaderActivity::class.java)
            .putExtra(QuranReaderActivity.EXTRA_SURAH, 1)
            .putExtra(QuranReaderActivity.EXTRA_AYAH, 1)
            .putExtra(QuranReaderActivity.EXTRA_PAGE, 1)
        val activity = Robolectric.buildActivity(QuranReaderActivity::class.java, intent).setup().get()
        shadowOf(Looper.getMainLooper()).idle()
        val root = activity.window.decorView
        root.measure(
            View.MeasureSpec.makeMeasureSpec(1080, View.MeasureSpec.EXACTLY),
            View.MeasureSpec.makeMeasureSpec(2340, View.MeasureSpec.EXACTLY)
        )
        root.layout(0, 0, 1080, 2340)
        shadowOf(Looper.getMainLooper()).idle()

        val page = pages(root).firstOrNull { it.width > 0 && it.height > 0 } ?: pages(root).firstOrNull()
        println("DIAG pages=" + pages(root).size + " chosen=" + (page != null) +
            " w=" + (page?.width ?: -1) + " h=" + (page?.height ?: -1))
        if (page == null) return
        val body = (0 until page.childCount).map { page.getChildAt(it) }
            .filterIsInstance<TextView>().firstOrNull { it.text is Spanned && it.text.length > 0 }
        println("DIAG body=" + (body != null) + " layout=" + (body?.layout != null) +
            " len=" + (body?.text?.length ?: -1))
        if (body == null) return
        val sp = body.text as Spanned
        val spans = sp.getSpans(0, sp.length, Any::class.java)
        println("DIAG spans=" + spans.size + " kinds=" + spans.map { it.javaClass.simpleName }.distinct().take(6))
        val layout = body.layout ?: return
        println("DIAG lines=" + layout.lineCount + " text=" + sp.toString().take(40))
        var tried = 0
        var picked = 0
        for (line in 0 until layout.lineCount) {
            val y = layout.getLineBaseline(line).toFloat() - 4f
            var x = 6f
            while (x < layout.width && tried < 40) {
                val off = body.getOffsetForPosition(x, y)
                tried++
                val down = SystemClock.uptimeMillis()
                val press = MotionEvent.obtain(down, down, MotionEvent.ACTION_DOWN, x, y, 0)
                page.dispatchTouchEvent(press)
                press.recycle()
                ShadowLooper.idleMainLooper(Duration.ofMillis(700).toMillis(), java.util.concurrent.TimeUnit.MILLISECONDS)
                val word = page.selectedWord()
                if (word.isNotBlank()) { picked++; if (picked <= 3) println("DIAG word at line=$line off=$off -> '$word'") }
                val up = MotionEvent.obtain(down, down + 800, MotionEvent.ACTION_UP, x, y, 0)
                page.dispatchTouchEvent(up)
                up.recycle()
                shadowOf(Looper.getMainLooper()).idle()
                x += 60f
            }
        }
        println("DIAG tried=$tried picked=$picked")
    }
}
