package com.gprayer.app

import android.content.Context
import android.os.Looper
import android.view.View
import android.widget.TextView
import androidx.test.core.app.ApplicationProvider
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

/**
 * SPEC: the default page fills the screen's width on any device - a narrow phone, an ordinary
 * one, a tablet. Not a small page with wide margins, and not one that runs off the edge.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class PageWidthTest {

    private fun page(widthPx: Int, heightPx: Int): WrittenPageView {
        val context = ApplicationProvider.getApplicationContext<Context>()
        Prefs.init(context)
        Prefs.quranTextScale = 1f
        Prefs.quranLargeReading = false
        val view = WrittenPageView(context)
        view.setPage(context, 49, Palette.of(context))
        view.measure(
            View.MeasureSpec.makeMeasureSpec(widthPx, View.MeasureSpec.EXACTLY),
            View.MeasureSpec.makeMeasureSpec(heightPx, View.MeasureSpec.EXACTLY)
        )
        view.layout(0, 0, widthPx, heightPx)
        shadowOf(Looper.getMainLooper()).idle()
        val bitmap = android.graphics.Bitmap.createBitmap(widthPx, heightPx, android.graphics.Bitmap.Config.ARGB_8888)
        view.draw(android.graphics.Canvas(bitmap))
        bitmap.recycle()
        return view
    }

    /** How wide the page's own text is, against the room the page has. */
    private fun fill(view: WrittenPageView, widthPx: Int): Pair<Int, Int> {
        val body = (0 until view.childCount).map { view.getChildAt(it) }
            .filterIsInstance<TextView>()
            .first { it.text is android.text.Spanned && it.text.isNotEmpty() }
        val room = body.width - body.paddingLeft - body.paddingRight
        val used = body.layout?.width ?: 0
        return used to room
    }

    @Test
    @Config(sdk = [33], qualifiers = "ar-rEG-w320dp-h640dp-xhdpi")
    fun aNarrowPhoneGetsAFullPage() {
        val view = page(640, 1280)
        val (used, room) = fill(view, 640)
        println("320dp: text $used of $room, type ${view.debugTextSizeSp()}sp")
        assertTrue("the text fills the width: $used of $room", used >= room * 0.97)
        assertTrue("and it is readable, not tiny: ${view.debugTextSizeSp()}", view.debugTextSizeSp() >= 10f)
    }

    @Test
    @Config(sdk = [33], qualifiers = "ar-rEG-w411dp-h891dp-xxhdpi")
    fun anOrdinaryPhoneGetsAFullPage() {
        val view = page(1080, 1900)
        val (used, room) = fill(view, 1080)
        println("411dp: text $used of $room, type ${view.debugTextSizeSp()}sp")
        assertTrue("the text fills the width: $used of $room", used >= room * 0.97)
    }

    @Test
    @Config(sdk = [33], qualifiers = "ar-rEG-w800dp-h1280dp-xhdpi")
    fun aWideScreenGetsAFullPageToo() {
        val view = page(1600, 2560)
        val (used, room) = fill(view, 1600)
        println("800dp: text $used of $room, type ${view.debugTextSizeSp()}sp")
        assertTrue("the text fills the width: $used of $room", used >= room * 0.97)
    }
}
