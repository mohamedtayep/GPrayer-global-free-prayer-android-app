package com.gprayer.app

import android.graphics.Bitmap
import android.graphics.Canvas
import android.os.Looper
import android.view.View
import android.widget.ImageButton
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
 * SPEC: the reader tools hide after three seconds, so a small handle must stay on screen
 * to bring them back — otherwise the only way back is a tap the reader has to guess.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33], qualifiers = "ar-rEG-w411dp-h891dp-xxhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class ReaderHandleTest {

    @Test
    fun theHandleIsThereWhenTheToolsAreHidden() {
        Prefs.init(ApplicationProvider.getApplicationContext())
        val controller = Robolectric.buildActivity(QuranReaderActivity::class.java).setup()
        shadowOf(Looper.getMainLooper()).idle()
        val activity = controller.get()

        activity.setChrome(false)
        shadowOf(Looper.getMainLooper()).idle()
        val handle = activity.findViewById<ImageButton>(R.id.chromeHandle)
        assertEquals("handle hidden with the tools", View.VISIBLE, handle.visibility)

        val root: View = activity.window.decorView
        root.measure(
            View.MeasureSpec.makeMeasureSpec(1080, View.MeasureSpec.EXACTLY),
            View.MeasureSpec.makeMeasureSpec(1900, View.MeasureSpec.EXACTLY)
        )
        root.layout(0, 0, 1080, 1900)
        val bitmap = Bitmap.createBitmap(1080, 1900, Bitmap.Config.ARGB_8888)
        root.draw(Canvas(bitmap))
        FileOutputStream("/tmp/shot-reader-handle.png").use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }

        activity.setChrome(true)
        shadowOf(Looper.getMainLooper()).idle()
        assertEquals("handle still up with the tools", View.GONE, activity.findViewById<ImageButton>(R.id.chromeHandle).visibility)
        assertTrue(true)
    }
}
