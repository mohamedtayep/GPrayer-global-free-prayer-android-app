package com.gprayer.app

import android.content.Context
import android.os.Looper
import androidx.test.core.app.ApplicationProvider
import com.gprayer.app.core.MushafLines
import com.gprayer.app.core.Palette
import com.gprayer.app.core.Prefs
import com.gprayer.app.ui.views.WrittenPageView
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** SPEC: the three sizes really differ on the printed pages too, and the page still fits. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33], qualifiers = "ar-rEG-w411dp-h891dp-xxhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class FontSizePagesTest {

    private fun render(page: Int): WrittenPageView {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val view = WrittenPageView(context)
        view.setPage(context, page, Palette.of(context))
        val ex = android.view.View.MeasureSpec.makeMeasureSpec(1080, android.view.View.MeasureSpec.EXACTLY)
        val ey = android.view.View.MeasureSpec.makeMeasureSpec(1900, android.view.View.MeasureSpec.EXACTLY)
        view.measure(ex, ey)
        view.layout(0, 0, 1080, 1900)
        shadowOf(Looper.getMainLooper()).idle()
        val bitmap = android.graphics.Bitmap.createBitmap(1080, 1900, android.graphics.Bitmap.Config.ARGB_8888)
        view.draw(android.graphics.Canvas(bitmap))
        bitmap.recycle()
        return view
    }

    @Test
    fun threeSizesOnPrintedPages() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        Prefs.init(context)
        for (page in listOf(49)) {
            val printed = MushafLines.of(context, page)?.size ?: -1
            val got = LinkedHashMap<String, Float>()
            for ((name, scale) in listOf("small" to 0.85f, "medium" to 1f, "large" to 1.18f)) {
                Prefs.quranTextScale = scale
                val view = render(page)
                got[name] = view.debugTextSizeSp()
                assertTrue(
                    "page $page keeps its printed lines at $name: drawn ${view.debugLineCount()} printed $printed",
                    printed <= 0 || view.debugLineCount() <= printed
                )
                assertTrue("page $page fits at $name", view.debugLastLineBottom() in 0..view.debugRoom() + 2)
            }
            println("page $page printed=$printed sizes=$got")
            assertTrue("page $page small < medium", got["small"]!! < got["medium"]!! - 0.3f)
            assertTrue("page $page medium <= large", got["large"]!! >= got["medium"]!! - 0.01f)
            // قرار محمد (٣٠ ديسمبر): «كبير» مسقوف عند اللي يدخل الصفحة، والصفحة المطبوعة
            // تفضل زي ما هي. فالصفحة المليانة (٤٩) «كبير» عندها = «متوسط» وده مش عيب.
        }
    }
}
