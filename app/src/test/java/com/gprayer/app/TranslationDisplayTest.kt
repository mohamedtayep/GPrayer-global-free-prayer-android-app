package com.gprayer.app

import android.graphics.Bitmap
import android.graphics.Canvas
import android.os.Looper
import android.view.View
import android.view.ViewGroup
import android.widget.TextView
import androidx.test.core.app.ApplicationProvider
import com.gprayer.app.core.Prefs
import com.gprayer.app.core.TranslationRepository
import com.gprayer.app.ui.QuranReaderActivity
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.FileOutputStream

/**
 * SPEC: the translation must actually reach the page. A settings row that flips a flag is
 * not the feature — this test fails unless the English text of ayah 1:1 is on screen when
 * the option is on, and gone when it is off.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33], qualifiers = "ar-rEG-w411dp-h891dp-xxhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class TranslationDisplayTest {

    private fun texts(view: View): List<String> {
        val out = ArrayList<String>()
        if (view is TextView) out.add(view.text?.toString().orEmpty())
        if (view is ViewGroup) for (i in 0 until view.childCount) out.addAll(texts(view.getChildAt(i)))
        return out
    }

    private fun render(on: Boolean, shot: String? = null): List<String> {
        val context = ApplicationProvider.getApplicationContext<android.content.Context>()
        Prefs.init(context)
        Prefs.translationOn = on
        Prefs.continuePage = 0
        val controller = Robolectric.buildActivity(QuranReaderActivity::class.java).setup()
        shadowOf(Looper.getMainLooper()).idle()
        val activity = controller.get()
        val root: View = activity.window.decorView
        root.measure(
            View.MeasureSpec.makeMeasureSpec(1080, View.MeasureSpec.EXACTLY),
            View.MeasureSpec.makeMeasureSpec(1900, View.MeasureSpec.EXACTLY)
        )
        root.layout(0, 0, 1080, 1900)
        if (shot != null) {
            val bitmap = Bitmap.createBitmap(1080, 1900, Bitmap.Config.ARGB_8888)
            root.draw(Canvas(bitmap))
            FileOutputStream("/tmp/shot-$shot.png").use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
        }
        return texts(root)
    }

    @Before
    fun freshSettings() {
        TestState.reset(androidx.test.core.app.ApplicationProvider.getApplicationContext())
    }

    @Test
    fun theEnglishTextIsOnThePageWhenTheOptionIsOn() {
        // SPEC: the stored text is not what the screen shows - forDisplay drops a bracketed
        // reference and makes the digits Latin. The test compares against what is displayed.
        val expected = TranslationRepository.forDisplay(
            TranslationRepository.ayah(ApplicationProvider.getApplicationContext(), 1, 1)
        )
        assertTrue("translation pack is empty for 1:1", expected.isNotBlank())
        val shown = render(on = true, shot = "reader-translation")
        assertTrue(
            "the page never shows the translation of 1:1; texts were: ${shown.take(12)}",
            shown.any { it.contains(expected.take(18)) }
        )
    }

    @Test
    fun theLastAyahOfThePageIsThereToo() {
        val context = ApplicationProvider.getApplicationContext<android.content.Context>()
        Prefs.init(context)
        Prefs.translationOn = true
        Prefs.continuePage = 0
        val controller = Robolectric.buildActivity(QuranReaderActivity::class.java).setup()
        shadowOf(Looper.getMainLooper()).idle()
        val shown = texts(controller.get().window.decorView)
        // Al-Fatiha page 1 ends at 1:7 — the strip must carry the whole page, not its head.
        val last = TranslationRepository.forDisplay(TranslationRepository.ayah(context, 1, 7))
        assertTrue("last ayah of the page missing", shown.any { it.contains(last.take(18)) })
    }

    @Test
    fun nothingIsShownWhenTheOptionIsOff() {
        val expected = TranslationRepository.ayah(ApplicationProvider.getApplicationContext(), 1, 1)
        val shown = render(on = false)
        assertFalse(
            "translation visible while the option is off",
            shown.any { it.contains(expected.take(18)) }
        )
    }
}
