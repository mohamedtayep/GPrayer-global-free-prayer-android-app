package com.gprayer.app

import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Canvas
import android.os.Looper
import android.view.View
import android.widget.ScrollView
import androidx.test.core.app.ApplicationProvider
import com.gprayer.app.core.AppTheme
import com.gprayer.app.core.Prefs
import com.gprayer.app.ui.MushafReaderActivity
import com.gprayer.app.ui.views.MushafPageImageView
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.FileOutputStream

/** تمرير واحد متواصل من أول صفحة ٢ لآخر صفحة ٤. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33], qualifiers = "ar-rEG-w360dp-h720dp-hdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class ScrollChainTest {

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
    fun oneContinuousScrollThroughThreePages() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        Prefs.init(context); Prefs.language = "ar"; Prefs.theme = AppTheme.WHITE
        Prefs.mushafAutoTurn = 0 // باليد: نفس السلسلة
        val intent = Intent(context, MushafReaderActivity::class.java).putExtra(MushafReaderActivity.EXTRA_PAGE, 1)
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
        val h = image.height
        assertEquals("the page keeps its full height", 1080, h)

        var seen = mutableListOf(image.page)
        var virtual = 0
        var broke = false
        repeat(52) { step ->
            val before = image.page
            scroll.scrollBy(0, 50)
            shadowOf(Looper.getMainLooper()).idle()
            virtual += 50
            val actual = (image.page - 1) * h + scroll.scrollY
            if (actual != virtual) broke = true
            if (image.page != before) seen.add(image.page)
            frame(root)
        }
        println("PROBE pages=" + seen + " virtual=" + virtual + " actualPage=" + image.page + " scrollY=" + scroll.scrollY + " continuous=" + !broke)
        assertEquals("it went through ١ ← ٢ ← ٣ in one run", listOf(1, 2, 3), seen)
        assertTrue("nothing jumped: the content offset grew by exactly what the finger moved", !broke)
    }
}
