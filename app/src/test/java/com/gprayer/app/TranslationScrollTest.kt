package com.gprayer.app

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.os.Looper
import android.view.View
import android.view.ViewGroup
import android.widget.ScrollView
import android.widget.TextView
import androidx.test.core.app.ApplicationProvider
import com.gprayer.app.core.Prefs
import com.gprayer.app.ui.QuranReaderActivity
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

/**
 * SPEC: the translation must be readable to its last word while the recitation bar and the
 * tools are on screen. Being present in the view tree is not the same as being reachable,
 * so this test scrolls to the bottom and checks the geometry against the bar.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33], qualifiers = "ar-rEG-w411dp-h891dp-xxhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class TranslationScrollTest {

    private fun find(root: View, tag: String): View? {
        if (root.tag == tag) return root
        if (root is ViewGroup) for (i in 0 until root.childCount) find(root.getChildAt(i), tag)?.let { return it }
        return null
    }

    private fun open(page: Int): QuranReaderActivity {
        val context = ApplicationProvider.getApplicationContext<Context>()
        Prefs.init(context)
        Prefs.translationOn = true
        Prefs.continuePage = 0
        val controller = Robolectric.buildActivity(QuranReaderActivity::class.java).setup()
        shadowOf(Looper.getMainLooper()).idle()
        return controller.get()
    }

    private fun layout(activity: QuranReaderActivity, width: Int = 1080, height: Int = 1900, shot: String? = null) {
        val root: View = activity.window.decorView
        root.measure(
            View.MeasureSpec.makeMeasureSpec(width, View.MeasureSpec.EXACTLY),
            View.MeasureSpec.makeMeasureSpec(height, View.MeasureSpec.EXACTLY)
        )
        root.layout(0, 0, width, height)
        if (shot != null) {
            val bitmap = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
            root.draw(Canvas(bitmap))
            FileOutputStream("/tmp/shot-$shot.png").use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
        }
    }

    @Test
    fun theStripNeverSitsUnderTheRecitationBar() {
        val activity = open(1)
        layout(activity)
        val found = find(activity.window.decorView, "translation_strip")
        val bar = activity.findViewById<View>(R.id.recitationBar)
        assertTrue("no translation strip on the page", found != null)
        val strip: View = found!!
        assertEquals("the bar must be on screen for this check", View.VISIBLE, bar.visibility)
        val stripBottom = IntArray(2).let { strip.getLocationInWindow(it); it[1] + strip.height }
        val barTop = IntArray(2).let { bar.getLocationInWindow(it); it[1] }
        assertTrue("translation ends at $stripBottom but the bar starts at $barTop", stripBottom <= barTop)
    }

    @Test
    fun scrollingReachesTheLastWordOfThePage() {
        val activity = open(1)
        layout(activity)
        val found = find(activity.window.decorView, "translation_strip") as? ScrollView
        assertTrue("no translation strip", found != null)
        val strip: ScrollView = found!!
        val column = strip.getChildAt(0)
        assertTrue("strip has no content", column.height > strip.height)
        strip.scrollTo(0, column.height)
        shadowOf(Looper.getMainLooper()).idle()
        // The bottom of the content is inside the viewport once scrolled to the end.
        assertTrue(
            "content ${column.height} not reachable inside a ${strip.height} viewport at scrollY=${strip.scrollY}",
            strip.scrollY + strip.height >= column.height
        )
        val last = lastText(column)
        assertTrue("last line has no height", last != null && last.height > 0)
        val lastBottom = last!!.bottom - strip.scrollY
        assertTrue("last line ends at $lastBottom, past the ${strip.height} viewport", lastBottom <= strip.height + 1)
    }

    @Test
    @Config(qualifiers = "ar-rEG-w320dp-h640dp-xhdpi")
    fun aLongPageOnASmallScreenKeepsTheLastLineAboveTheBar() {
        val activity = open(1)
        layout(activity, 640, 1280, shot = "reader-translation-small")
        val found = find(activity.window.decorView, "translation_strip") as? ScrollView
        assertTrue("no strip on a small screen", found != null)
        val strip: ScrollView = found!!
        val bar = activity.findViewById<View>(R.id.recitationBar)
        val stripBottom = IntArray(2).let { strip.getLocationInWindow(it); it[1] + strip.height }
        val barTop = IntArray(2).let { bar.getLocationInWindow(it); it[1] }
        assertTrue("small screen: strip $stripBottom overlaps bar $barTop", stripBottom <= barTop)
        strip.scrollTo(0, strip.getChildAt(0).height)
        shadowOf(Looper.getMainLooper()).idle()
        assertTrue(strip.scrollY + strip.height >= strip.getChildAt(0).height)
    }

    private fun lastText(view: View): TextView? {
        if (view is TextView) return view
        if (view is ViewGroup) {
            for (i in view.childCount - 1 downTo 0) lastText(view.getChildAt(i))?.let { return it }
        }
        return null
    }
}
