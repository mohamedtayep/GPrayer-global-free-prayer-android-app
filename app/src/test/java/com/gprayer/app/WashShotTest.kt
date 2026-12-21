package com.gprayer.app

import android.content.Context
import android.view.View
import androidx.test.core.app.ApplicationProvider
import com.gprayer.app.core.Palette
import com.gprayer.app.core.Prefs
import com.gprayer.app.ui.views.WrittenPageView
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** SPEC: what the reader sees while the recitation runs - the verse being played, washed whole. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33], qualifiers = "ar-rEG-w411dp-h891dp-xxhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class WashShotTest {

    @Test
    fun theVerseBeingRecitedIsWashedWhole() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        Prefs.init(context)
        Prefs.nightMode = true
        val view = WrittenPageView(context)
        view.setPage(context, 2, Palette.of(context))
        view.measure(
            View.MeasureSpec.makeMeasureSpec(1080, View.MeasureSpec.EXACTLY),
            View.MeasureSpec.makeMeasureSpec(1900, View.MeasureSpec.EXACTLY)
        )
        view.layout(0, 0, 1080, 1900)
        val tint = (Palette.of(context).gold and 0x00FFFFFF) or 0x33
        val heard = (Palette.of(context).gold and 0x00FFFFFF) or 0x14
        view.markListened(2, 1, heard)
        view.markListened(2, 2, heard)
        view.highlightVerse(2, 3, tint)
        val bitmap = android.graphics.Bitmap.createBitmap(1080, 1900, android.graphics.Bitmap.Config.ARGB_8888)
        view.draw(android.graphics.Canvas(bitmap))
        java.io.FileOutputStream("/tmp/wash-page2.png").use {
            bitmap.compress(android.graphics.Bitmap.CompressFormat.PNG, 100, it)
        }
        bitmap.recycle()
    }
}
