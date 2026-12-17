package com.gprayer.app

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.os.Looper
import android.view.View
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

/** The way out and the text/artwork switch stay on the page: no tap needed to find them. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33], qualifiers = "ar-rEG-w411dp-h891dp-xxhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class ReaderButtonsTest {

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

    private fun open(images: Boolean): QuranReaderActivity {
        val context = ApplicationProvider.getApplicationContext<Context>()
        Prefs.init(context)
        Prefs.mushafImages = images
        val controller = Robolectric.buildActivity(QuranReaderActivity::class.java).setup()
        shadowOf(Looper.getMainLooper()).idle()
        return controller.get()
    }

    @Test
    fun bothButtonsAreThereBeforeAnyTouch() {
        for (images in booleanArrayOf(true, false)) {
            val reader = open(images)
            // Nothing is tapped, no chrome is asked for: the buttons are simply on the page.
            val home = reader.findViewById<View>(R.id.readerHome)
            val mode = reader.findViewById<View>(R.id.readerMode)
            assertEquals("home button hidden at open (images=$images)", View.VISIBLE, home.visibility)
            assertEquals("mode button hidden at open (images=$images)", View.VISIBLE, mode.visibility)
            assertTrue("home button is not shown (images=$images)", home.isShown)
            assertTrue("mode button is not shown (images=$images)", mode.isShown)
            assertEquals("the mode chip says the wrong thing", if (images) "نص" else "صور",
                (mode as TextView).text.toString())
            shot(reader.window.decorView, if (images) "open-images" else "open-text")
        }
    }

    @Test
    fun theButtonsStayWhenTheBarComesAndGoes() {
        val reader = open(true)
        reader.setChrome(true)
        shadowOf(Looper.getMainLooper()).idle()
        assertEquals(View.VISIBLE, reader.findViewById<View>(R.id.readerHome).visibility)
        assertEquals(View.VISIBLE, reader.findViewById<View>(R.id.readerMode).visibility)
        reader.setChrome(false)
        shadowOf(Looper.getMainLooper()).idle()
        assertEquals(View.VISIBLE, reader.findViewById<View>(R.id.readerHome).visibility)
        assertEquals(View.VISIBLE, reader.findViewById<View>(R.id.readerMode).visibility)
        // SPEC: reader v19 — the floating toolbar is what comes and goes.
        assertEquals(View.GONE, reader.findViewById<View>(R.id.readerToolbar).visibility)
    }
}
