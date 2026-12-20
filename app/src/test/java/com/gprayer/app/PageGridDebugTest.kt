package com.gprayer.app

import android.content.Context
import android.content.Intent
import android.os.Looper
import android.view.View
import android.view.ViewGroup
import android.widget.TextView
import androidx.test.core.app.ApplicationProvider
import com.gprayer.app.core.Prefs
import com.gprayer.app.ui.QuranReaderActivity
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33], qualifiers = "ar-rEG-w411dp-h891dp-xxhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class PageGridDebugTest {

    private fun context(): Context = ApplicationProvider.getApplicationContext()

    @Test
    fun dump() {
        Prefs.init(context())
        Prefs.language = "ar"
        val intent = Intent(context(), QuranReaderActivity::class.java)
            .putExtra(QuranReaderActivity.EXTRA_PAGE, 294)
        val root: View = Robolectric.buildActivity(QuranReaderActivity::class.java, intent).setup().get().window.decorView
        shadowOf(Looper.getMainLooper()).idle()
        root.measure(
            View.MeasureSpec.makeMeasureSpec(1233, View.MeasureSpec.EXACTLY),
            View.MeasureSpec.makeMeasureSpec(2673, View.MeasureSpec.EXACTLY)
        )
        root.layout(0, 0, 1233, 2673)
        shadowOf(Looper.getMainLooper()).idle()
        val out = StringBuilder()
        val lay = com.gprayer.app.core.MushafLayout.await(context(), 3000L)
        out.append("layout=" + (lay != null) + " probe=" + com.gprayer.app.core.MushafLayout.probe(context()) + "\n")
        if (lay != null) out.append("lines294=" + lay.lineCount(294) + "\n")
        walk(root, out, 0)
        java.io.File("/tmp/grid-debug.txt").writeText(out.toString())
    }

    private fun walk(v: View, out: StringBuilder, depth: Int) {
        val name = v.javaClass.simpleName
        if (name.contains("WrittenPage") || v is TextView && (v as TextView).text?.length ?: 0 > 300) {
            out.append("$name size=${v.width}x${v.height}")
            if (name.contains("WrittenPage")) {
                out.append(" reject=" + (v as com.gprayer.app.ui.views.WrittenPageView).printedReject)
            }
            if (v is TextView) {
                out.append(" lines=${v.lineCount} spacingExtra=${v.lineSpacingExtra} mult=${v.lineSpacingMultiplier}")
                out.append(" textSize=${v.textSize / v.resources.displayMetrics.scaledDensity}sp")
                out.append(" h=${v.height} padding=${v.paddingTop}/${v.paddingBottom}")
            }
            out.append("\n")
        }
        if (v is ViewGroup) for (i in 0 until v.childCount) walk(v.getChildAt(i), out, depth + 1)
    }
}
