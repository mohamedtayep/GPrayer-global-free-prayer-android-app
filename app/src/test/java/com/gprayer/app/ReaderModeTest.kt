package com.gprayer.app

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.os.Looper
import android.view.View
import android.view.ViewGroup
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
import org.robolectric.shadows.ShadowDialog
import java.io.FileOutputStream

/** Text and image modes, the switch inside the reader, and the verse sheet. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33], qualifiers = "ar-rEG-w411dp-h891dp-xxhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class ReaderModeTest {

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

    private fun tagged(root: View, prefix: String): View? {
        if (root.tag is String && (root.tag as String).startsWith(prefix)) return root
        if (root is ViewGroup) {
            for (i in 0 until root.childCount) {
                val found = tagged(root.getChildAt(i), prefix)
                if (found != null) return found
            }
        }
        return null
    }

    private fun texts(view: View): List<String> {
        val out = ArrayList<String>()
        if (view is TextView) out.add(view.text?.toString().orEmpty())
        if (view is ViewGroup) for (i in 0 until view.childCount) out.addAll(texts(view.getChildAt(i)))
        return out
    }

    @Test
    fun theSwitchFlipsBetweenTextAndImages() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        Prefs.init(context)
        Prefs.mushafImages = true
        val controller = Robolectric.buildActivity(QuranReaderActivity::class.java).setup()
        shadowOf(Looper.getMainLooper()).idle()
        val reader = controller.get()
        reader.setChrome(true)
        shadowOf(Looper.getMainLooper()).idle()

        val mode = reader.findViewById<TextView>(R.id.readerMode)
        assertTrue("the mode button is not visible", mode.isShown)
        assertEquals("نص", mode.text.toString())
        shot(reader.window.decorView, "reader-images")

        mode.performClick()
        shadowOf(Looper.getMainLooper()).idle()
        assertEquals(false, Prefs.mushafImages)
        assertEquals("صور", mode.text.toString())
        shot(reader.window.decorView, "reader-text")
        assertTrue("text mode did not switch the page", tagged(reader.window.decorView, "text_") != null)
        assertTrue("the artwork is still on screen", tagged(reader.window.decorView, "page_") == null)
    }

    @Test
    fun theVerseSheetOffersCopyShareAndBookmark() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        Prefs.init(context)
        Prefs.mushafImages = false
        val controller = Robolectric.buildActivity(QuranReaderActivity::class.java).setup()
        shadowOf(Looper.getMainLooper()).idle()
        val reader = controller.get()
        reader.showAyah(2, 5)
        shadowOf(Looper.getMainLooper()).idle()

        val dialog = ShadowDialog.getLatestDialog()
        assertTrue("no verse sheet", dialog != null)
        assertTrue("the sheet never showed", dialog!!.isShowing)
        val labels = texts(dialog!!.window!!.decorView)
        assertTrue("no copy: $labels", labels.any { it.contains("نسخ") })
        assertTrue("no share: $labels", labels.any { it.contains("مشاركة") })
        assertTrue("no bookmark: $labels", labels.any { it.contains("حفظ علامة") })
        shot(dialog.window!!.decorView, "verse-sheet")
    }
}
