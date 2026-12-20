package com.gprayer.app

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.gprayer.app.core.Prefs
import com.gprayer.app.ui.views.QcfPageView
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * Every page of the book at the page's real pitch: no line may run wider than the measure, or its
 * words would overlap. Page 1 alone proves nothing - the widest line in the whole mushaf is the
 * one that decides the ink's size.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33], qualifiers = "ar-rEG-w411dp-h891dp-xxhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class QcfFitTest {

    private fun context(): Context = ApplicationProvider.getApplicationContext()

    @Test
    fun everyPageFitsItsMeasure() {
        val ctx = context()
        System.clearProperty("qcf.font.dir")
        val packDir = java.io.File(ctx.filesDir, "qcf").apply { mkdirs() }
        java.io.File("/tmp").listFiles { f -> f.name.matches(Regex("qcf-\\d+\\.zip")) }
            ?.sortedBy { it.name }
            ?.forEach { pack ->
                val target = java.io.File(packDir, pack.name)
                if (!target.isFile) pack.copyTo(target, overwrite = true)
            }
        Prefs.init(ctx)
        Prefs.language = "ar"
        val view = QcfPageView(ctx)
        view.measure(
            android.view.View.MeasureSpec.makeMeasureSpec(1080, android.view.View.MeasureSpec.EXACTLY),
            android.view.View.MeasureSpec.makeMeasureSpec(2400, android.view.View.MeasureSpec.EXACTLY)
        )
        view.layout(0, 0, 1080, 2400)
        var worstPage = 0
        var worst = 0f
        var smallestFit = 1f
        var smallestFitPage = 0
        val over = StringBuilder()
        for (page in 1..604) {
            view.setPage(ctx, page, com.gprayer.app.core.Palette.of(ctx))
            val share = view.widestLineShare()
            if (share > worst) { worst = share; worstPage = page }
            if (view.inkFit < smallestFit) { smallestFit = view.inkFit; smallestFitPage = page }
            if (share > 1.001f) over.append("p$page=${"%.3f".format(share)} ")
        }
        println("QCF FIT: widest share $worst on page $worstPage; smallest ink fit $smallestFit on page $smallestFitPage")
        assertTrue("lines wider than the measure: $over", over.isEmpty())
    }
}
