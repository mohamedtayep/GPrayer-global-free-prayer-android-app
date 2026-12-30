package com.gprayer.app

import android.content.Context
import android.os.Looper
import android.view.View
import android.view.ViewGroup
import androidx.test.core.app.ApplicationProvider
import com.gprayer.app.core.Prefs
import com.gprayer.app.ui.QuranReaderActivity
import com.gprayer.app.ui.views.WrittenPageView
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** حدود ظل الآية في الوضع النصي: كل آية بتتظلل على كلماتها هي بس. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33], qualifiers = "ar-rEG-w360dp-h780dp-xxhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class HighlightBoundsTest {

    private val context: Context get() = ApplicationProvider.getApplicationContext()

    @Test
    fun spanBounds() {
        com.gprayer.app.core.Fonts.renderOverride = true
        Prefs.init(context); Prefs.onboarded = true; Prefs.mushafTextMode = true; Prefs.nightTheme = false
        val intent = android.content.Intent(context, QuranReaderActivity::class.java)
            .putExtra(QuranReaderActivity.EXTRA_SURAH, 2)
            .putExtra(QuranReaderActivity.EXTRA_AYAH, 255)
        val a = Robolectric.buildActivity(QuranReaderActivity::class.java, intent).setup().get()
        val root = a.window.decorView
        root.measure(
            View.MeasureSpec.makeMeasureSpec(1080, View.MeasureSpec.EXACTLY),
            View.MeasureSpec.makeMeasureSpec(2340, View.MeasureSpec.EXACTLY)
        )
        root.layout(0, 0, 1080, 2340)
        shadowOf(Looper.getMainLooper()).idle()

        a.openVerseForTest(2, 255)
        shadowOf(Looper.getMainLooper()).idle()

        val views = ArrayList<WrittenPageView>()
        fun walk(v: View) {
            if (v is WrittenPageView) views.add(v)
            if (v is ViewGroup) for (i in 0 until v.childCount) walk(v.getChildAt(i))
        }
        walk(root)
        println("HL pages=" + views.size)
        for (v in views) {
            val holds = v.holdsVerse(2, 255)
            println("HL page holds=" + holds + " washes=" + v.debugWashCount())
            if (!holds) continue
            val parts = v.verseSlices(2, 255)
            println("HL slices=" + parts.size + " lens=" + parts.joinToString(",") { it.length.toString() } +
                " total=" + parts.sumOf { it.length })
            println("HL washes=" + v.debugWashCount())
            if (v.debugWashCount() != parts.size) {
                println("HL FAIL: the wash covers " + v.debugWashCount() + " of " + parts.size + " slices")
            } else {
                println("HL OK: every slice of the verse is washed")
            }
        }
        a.clearVerseHighlight()
        shadowOf(Looper.getMainLooper()).idle()
        for (v in views) println("HL after-clear washes=" + v.debugWashCount())
    }
}
