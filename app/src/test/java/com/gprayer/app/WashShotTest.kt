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
        Prefs.nightTheme = false
        val view = WrittenPageView(context)
        view.setPage(context, 2, Palette.of(context))
        view.measure(
            View.MeasureSpec.makeMeasureSpec(1080, View.MeasureSpec.EXACTLY),
            View.MeasureSpec.makeMeasureSpec(1900, View.MeasureSpec.EXACTLY)
        )
        view.layout(0, 0, 1080, 1900)
        val tint = (Palette.of(context).gold and 0x00FFFFFF) or (0x4D shl 24)
        val heard = (Palette.of(context).gold and 0x00FFFFFF) or (0x0F shl 24)
        view.markListened(2, 1, heard)
        view.markListened(2, 2, heard)
        view.highlightVerse(2, 3, tint)
        val spannable = view.pageText() as android.text.Spannable
        val marks = spannable.getSpans(0, spannable.length, android.text.style.BackgroundColorSpan::class.java)
        println("background spans: " + marks.size + " at " + marks.map { spannable.getSpanStart(it) to spannable.getSpanEnd(it) })
        println("text length: " + spannable.length)
        val drawn = view.drawnText()
        println("body text is the content: " + (drawn === spannable))
        println("marks on the drawn text: " + (drawn as? android.text.Spanned)?.let {
            it.getSpans(0, it.length, android.text.style.BackgroundColorSpan::class.java).size
        })
        println("washes: " + view.debugWashCount() + " layout: " + view.debugHasLayout() + " body: " + view.debugBodyRect())
        view.invalidate()
        val bitmap = android.graphics.Bitmap.createBitmap(1080, 1900, android.graphics.Bitmap.Config.ARGB_8888)
        val canvas = android.graphics.Canvas(bitmap)
        canvas.drawColor(Palette.of(context).bg)
        view.draw(canvas)
        java.io.FileOutputStream("/tmp/wash-page2.png").use {
            bitmap.compress(android.graphics.Bitmap.CompressFormat.PNG, 100, it)
        }
        bitmap.recycle()

        // the page the recitation turned to: verse 6 of al-baqarah, washed on the page it lives on
        val turned = WrittenPageView(context)
        turned.setPage(context, 3, Palette.of(context))
        turned.measure(
            View.MeasureSpec.makeMeasureSpec(1080, View.MeasureSpec.EXACTLY),
            View.MeasureSpec.makeMeasureSpec(1900, View.MeasureSpec.EXACTLY)
        )
        turned.layout(0, 0, 1080, 1900)
        turned.highlightVerse(2, 6, tint)
        val shot2 = android.graphics.Bitmap.createBitmap(1080, 1900, android.graphics.Bitmap.Config.ARGB_8888)
        val canvas2 = android.graphics.Canvas(shot2)
        canvas2.drawColor(Palette.of(context).bg)
        turned.draw(canvas2)
        java.io.FileOutputStream("/tmp/turned-page3.png").use {
            shot2.compress(android.graphics.Bitmap.CompressFormat.PNG, 100, it)
        }
        shot2.recycle()
    }
}
