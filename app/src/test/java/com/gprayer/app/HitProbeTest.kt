package com.gprayer.app

import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Canvas
import android.os.Looper
import android.view.View
import android.view.ViewGroup
import android.widget.TextView
import androidx.test.core.app.ApplicationProvider
import com.gprayer.app.core.Prefs
import com.gprayer.app.core.QuranPages
import com.gprayer.app.ui.QuranReaderActivity
import com.gprayer.app.ui.views.WrittenPageView
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33], qualifiers = "ar-rEG-w411dp-h891dp-xxhdpi")
class HitProbeTest {

    private fun pages(view: View): List<WrittenPageView> {
        val out = ArrayList<WrittenPageView>()
        if (view is WrittenPageView) out.add(view)
        if (view is ViewGroup) for (i in 0 until view.childCount) out.addAll(pages(view.getChildAt(i)))
        return out
    }

    private fun report(tag: String, page: WrittenPageView) {
        val body = (0 until page.childCount).map { page.getChildAt(it) }.filterIsInstance<TextView>()
            .firstOrNull { it.text.length > 0 }
        println("PROBE[$tag] page=${page.width}x${page.height} children=${page.childCount} body=${body?.let { "${it.width}x${it.height} layout=${it.layout != null} lines=${it.layout?.lineCount} textLen=${it.text.length} measured=${it.isLaidOut}" }}")
    }

    @Test
    fun pathA_layoutOnly() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        Prefs.init(context); Prefs.quranContinuous = false; Prefs.quranTwoPage = false
        val intent = Intent(context, QuranReaderActivity::class.java)
            .putExtra(QuranReaderActivity.EXTRA_SURAH, 2)
            .putExtra(QuranReaderActivity.EXTRA_AYAH, 1)
            .putExtra(QuranReaderActivity.EXTRA_PAGE, QuranPages.pageOf(context, 2, 1))
        val controller = Robolectric.buildActivity(QuranReaderActivity::class.java, intent).setup()
        shadowOf(Looper.getMainLooper()).idle()
        val root = controller.get().window.decorView
        root.measure(View.MeasureSpec.makeMeasureSpec(1080, View.MeasureSpec.EXACTLY),
            View.MeasureSpec.makeMeasureSpec(1900, View.MeasureSpec.EXACTLY))
        root.layout(0, 0, 1080, 1900)
        shadowOf(Looper.getMainLooper()).idle()
        val page = pages(root).firstOrNull { it.width > 0 } ?: pages(root).first()
        report("layoutOnly", page)
        val bmp = Bitmap.createBitmap(1080, 1900, Bitmap.Config.ARGB_8888)
        root.draw(Canvas(bmp))
        report("afterDraw", page)
        root.measure(View.MeasureSpec.makeMeasureSpec(1080, View.MeasureSpec.EXACTLY),
            View.MeasureSpec.makeMeasureSpec(1900, View.MeasureSpec.EXACTLY))
        root.layout(0, 0, 1080, 1900)
        report("secondPass", page)
    }
}
