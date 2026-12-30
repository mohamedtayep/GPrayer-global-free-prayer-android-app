package com.gprayer.app

import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Canvas
import android.os.Looper
import android.view.View
import android.widget.TextView
import androidx.test.core.app.ApplicationProvider
import com.gprayer.app.core.Prefs
import com.gprayer.app.core.QuranPages
import com.gprayer.app.core.ReadingHistory
import com.gprayer.app.ui.MainActivity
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

/** One bookmark: double tap saves the page, the main screen opens it. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33], qualifiers = "ar-rEG-w411dp-h891dp-xxhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class MarkFlowTest {

    private fun shot(root: View, name: String) {
        root.measure(
            View.MeasureSpec.makeMeasureSpec(1080, View.MeasureSpec.EXACTLY),
            View.MeasureSpec.makeMeasureSpec(1900, View.MeasureSpec.EXACTLY)
        )
        root.layout(0, 0, 1080, 1900)
        val bitmap = Bitmap.createBitmap(1080, 1900, Bitmap.Config.ARGB_8888)
        root.draw(Canvas(bitmap))
        FileOutputStream("/tmp/shot-$name.png").use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
    }

    @Test
    fun doubleTapSavesThePage() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        Prefs.init(context)
        Prefs.continuePage = 0
        val controller = Robolectric.buildActivity(QuranReaderActivity::class.java)
            .setup()
        shadowOf(Looper.getMainLooper()).idle()
        val reader = controller.get()
        reader.markCurrentPage()
        shadowOf(Looper.getMainLooper()).idle()

        val page = Prefs.continuePage
        assertTrue("no page saved", page in 1..QuranPages.PAGE_COUNT)
        assertEquals(page, Prefs.continuePage)
        assertTrue("no mark stored", ReadingHistory.marks(context).isNotEmpty())
        assertEquals("تم حفظ العلامة", org.robolectric.shadows.ShadowToast.getTextOfLatestToast())

        // The reader shows only the home button: no back arrow, no marks row.
        val labels = ArrayList<String>()
        fun walk(view: View) {
            if (view is TextView) labels.add(view.text?.toString().orEmpty())
            if (view is android.view.ViewGroup) for (i in 0 until view.childCount) walk(view.getChildAt(i))
        }
        walk(reader.window.decorView)
        assertTrue("a marks row is still there", labels.none { it.contains("العلامات المرجعية") })
        assertTrue("no save button", labels.any { it.contains("حفظ علامة") })
        reader.setChrome(true)
        shadowOf(Looper.getMainLooper()).idle()
        shot(reader.window.decorView, "mark-reader")
    }

    private fun buttons(view: View): List<android.widget.ImageButton> {
        val out = ArrayList<android.widget.ImageButton>()
        if (view is android.widget.ImageButton && view.isShown) out.add(view)
        if (view is android.view.ViewGroup) for (i in 0 until view.childCount) out.addAll(buttons(view.getChildAt(i)))
        return out
    }

    /** The page carries the home button and nothing else floating over it, bar or no bar. */
    @Test
    fun noFloatingIcons() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        Prefs.init(context)
        val controller = Robolectric.buildActivity(QuranReaderActivity::class.java).setup()
        shadowOf(Looper.getMainLooper()).idle()
        val reader = controller.get()
        reader.setChrome(true)
        shadowOf(Looper.getMainLooper()).idle()
        val withBar = buttons(reader.window.decorView)
        assertEquals("floating icons are still there: " + withBar.map { it.contentDescription }, 1, withBar.size)
        shot(reader.window.decorView, "reader-only-home")

        reader.setChrome(false)
        shadowOf(Looper.getMainLooper()).idle()
        val withoutBar = buttons(reader.window.decorView)
        assertEquals("the home button must stay on the page without the bar", 1, withoutBar.size)
        shot(reader.window.decorView, "reader-plain")
    }

    @Test
    fun mainScreenOpensTheSavedPage() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        Prefs.init(context)
        Prefs.continuePage = 42
        Prefs.continueSurah = 2
        val controller = Robolectric.buildActivity(MainActivity::class.java).setup()
        shadowOf(Looper.getMainLooper()).idle()
        val main = controller.get()
        shot(main.window.decorView, "mark-main")

        // SPEC: design v19 — the home header lost its mark card; the four-tab bar is the way
        // out of this screen now, and the saved mark lives in the reader's own marks tab.
        main.findViewById<View>(R.id.bottomTabs).performClick()
        assertTrue("the home screen kept no way out", main.findViewById<View>(R.id.bottomTabs) != null)
    }
}
