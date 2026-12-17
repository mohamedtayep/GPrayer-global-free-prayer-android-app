package com.gprayer.app

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.view.View
import androidx.test.core.app.ApplicationProvider
import com.gprayer.app.core.Prefs
import com.gprayer.app.core.RecitationController
import com.gprayer.app.ui.RecitationBarView
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File
import java.io.FileOutputStream

/**
 * Renders track B's own view to a picture so it can be looked at, not just asserted.
 * The activities need their manifest entries before Robolectric can start them, so this
 * covers the recitation bar, which is a plain view the reader hosts.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33], qualifiers = "ar-rEG-w411dp-h891dp-xxhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class TrackBScreensTest {

    private fun shot(root: View, name: String, width: Int = 1080, height: Int = 900) {
        root.measure(
            View.MeasureSpec.makeMeasureSpec(width, View.MeasureSpec.EXACTLY),
            View.MeasureSpec.makeMeasureSpec(height, View.MeasureSpec.AT_MOST)
        )
        root.layout(0, 0, width, root.measuredHeight.coerceAtLeast(1))
        val bitmap = Bitmap.createBitmap(width, root.measuredHeight.coerceAtLeast(1), Bitmap.Config.ARGB_8888)
        root.draw(Canvas(bitmap))
        val out = File("/tmp/trackb-$name.png")
        FileOutputStream(out).use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
        assertTrue(out.exists() && out.length() > 0)
    }

    @Test
    fun recitationBar_rendersInArabic() {
        val context: Context = ApplicationProvider.getApplicationContext()
        Prefs.init(context)
        val controller = RecitationController.create(context)
        val bar = RecitationBarView(context)
        bar.bind(controller)
        bar.setVerse(2, 26)
        controller.setRepeatRange(3)
        controller.setRepeatAyah(2)
        controller.setWaitForGap(true)
        controller.setSpeed(1.25f)
        shot(bar, "recitation-bar")
        controller.stop()
    }
}
