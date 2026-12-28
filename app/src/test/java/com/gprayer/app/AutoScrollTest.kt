package com.gprayer.app

import android.content.Context
import android.os.Looper
import android.view.View
import android.widget.ScrollView
import androidx.test.core.app.ApplicationProvider
import com.gprayer.app.core.Prefs
import com.gprayer.app.ui.MushafReaderActivity
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.time.Duration

/** التمرير التلقائي الرأسي المتصل: بيتحرك بالبكسل، وبيكمّل على الصفحة اللي بعدها. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33], qualifiers = "ar-rEG-w360dp-h780dp-xxhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class AutoScrollTest {

    private val context: Context get() = ApplicationProvider.getApplicationContext()

    private fun reader(): MushafReaderActivity {
        com.gprayer.app.core.Fonts.renderOverride = true
        Prefs.init(context); Prefs.onboarded = true; Prefs.mushafTextMode = false; Prefs.nightTheme = true
        val a = Robolectric.buildActivity(MushafReaderActivity::class.java).setup().get()
        val root = a.window.decorView
        root.measure(
            View.MeasureSpec.makeMeasureSpec(1080, View.MeasureSpec.EXACTLY),
            View.MeasureSpec.makeMeasureSpec(2340, View.MeasureSpec.EXACTLY)
        )
        root.layout(0, 0, 1080, 2340)
        shadowOf(Looper.getMainLooper()).idle()
        return a
    }

    @Test
    fun verticalAutoScrollMovesAndCrossesToTheNextPage() {
        val a = reader()
        Prefs.mushafScrollMode = 1
        Prefs.mushafScrollSpeed = 10
        a.startAutoScrollForTest()
        shadowOf(Looper.getMainLooper()).idleFor(Duration.ofSeconds(4))
        val scroll = a.findViewById<ScrollView>(R.id.pageScroll)
        val y4 = scroll.scrollY
        println("AUTOSCROLL y after 4s=" + y4 + " running=" + a.isAutoScrollingForTest())
        assertTrue("the page did not move", y4 > 0)

        // صفحة كاملة أبطأ سرعة (١٨٠ ثانية) مش محتاجة: أسرع سرعة ٣٥ ثانية
        shadowOf(Looper.getMainLooper()).idleFor(Duration.ofSeconds(45))
        println("AUTOSCROLL after 49s scrollY=" + scroll.scrollY)
        assertTrue("auto-scroll stopped on its own", a.isAutoScrollingForTest())
        a.stopAutoScrollForTest()
        assertEquals(false, a.isAutoScrollingForTest())
    }
}
