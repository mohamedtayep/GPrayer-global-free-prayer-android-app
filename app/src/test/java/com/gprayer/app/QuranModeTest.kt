package com.gprayer.app

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.os.Looper
import android.view.View
import android.widget.TextView
import androidx.test.core.app.ApplicationProvider
import com.gprayer.app.core.Prefs
import com.gprayer.app.ui.MainActivity
import com.gprayer.app.ui.QuranActivity
import com.gprayer.app.ui.QuranModeActivity
import com.gprayer.app.ui.QuranReaderActivity
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.FileOutputStream

/** Home keeps its three cards; the Quran card asks text or images before the reader opens. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33], qualifiers = "ar-rEG-w411dp-h891dp-xxhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class QuranModeTest {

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

    private fun ready() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        Prefs.init(context)
        Prefs.onboarded = true
    }

    @Test
    fun homeKeepsThreeCardsAndTheQuranCardAsksFirst() {
        ready()
        val controller = Robolectric.buildActivity(MainActivity::class.java).setup()
        shadowOf(Looper.getMainLooper()).idle()
        val home = controller.get()
        shot(home.window.decorView, "home-three-cards")
        for (id in intArrayOf(R.id.btnQuranCard, R.id.btnMarkCard, R.id.btnLibraryCard)) {
            assertTrue("card $id is missing from home", home.findViewById<View>(id).isShown)
        }
        assertEquals("home grew another card", null, home.findViewById<View>(R.id.cardQuranText))
        home.findViewById<View>(R.id.btnQuranCard).performClick()
        shadowOf(Looper.getMainLooper()).idle()
        assertEquals(
            QuranModeActivity::class.java.name,
            shadowOf(home).nextStartedActivity?.component?.className
        )
    }

    @Test
    fun theChoiceScreenOffersTextImagesAndTheIndex() {
        ready()
        Prefs.quranLastPage = 96
        val controller = Robolectric.buildActivity(QuranModeActivity::class.java).setup()
        shadowOf(Looper.getMainLooper()).idle()
        val screen = controller.get()
        shot(screen.window.decorView, "quran-choice")

        val labels = ArrayList<String>()
        fun walk(view: View) {
            if (view is TextView) labels.add(view.text?.toString().orEmpty())
            if (view is android.view.ViewGroup) for (i in 0 until view.childCount) walk(view.getChildAt(i))
        }
        walk(screen.window.decorView)
        assertTrue("no title: $labels", labels.any { it.contains("القرآن الكريم") })
        assertTrue("no text card: $labels", labels.any { it == "القرآن نص" })
        assertTrue("no images card: $labels", labels.any { it == "القرآن صور" })
        assertTrue("no index link: $labels", labels.any { it.contains("فهرس السور") })
        assertTrue("a card is not shown", screen.findViewById<View>(R.id.cardQuranText).isShown)
        assertTrue("a card is not shown", screen.findViewById<View>(R.id.cardQuranImages).isShown)
    }

    @Test
    fun theTextCardOpensTheWrittenPageAndTheImagesCardTheArtwork() {
        ready()
        Prefs.quranLastPage = 96

        Prefs.mushafImages = true
        var controller = Robolectric.buildActivity(QuranModeActivity::class.java).setup()
        shadowOf(Looper.getMainLooper()).idle()
        var screen = controller.get()
        screen.findViewById<View>(R.id.cardQuranText).performClick()
        shadowOf(Looper.getMainLooper()).idle()
        assertFalse("the text card did not choose the written page", Prefs.mushafImages)
        var started = shadowOf(screen).nextStartedActivity
        assertEquals(QuranReaderActivity::class.java.name, started!!.component?.className)
        assertEquals(96, started.getIntExtra(QuranReaderActivity.EXTRA_PAGE, 0))

        Prefs.mushafImages = false
        controller = Robolectric.buildActivity(QuranModeActivity::class.java).setup()
        shadowOf(Looper.getMainLooper()).idle()
        screen = controller.get()
        screen.findViewById<View>(R.id.cardQuranImages).performClick()
        shadowOf(Looper.getMainLooper()).idle()
        assertTrue("the images card did not choose the artwork", Prefs.mushafImages)
        started = shadowOf(screen).nextStartedActivity
        assertEquals(96, started!!.getIntExtra(QuranReaderActivity.EXTRA_PAGE, 0))
    }

    @Test
    fun theIndexIsStillOneTapAway() {
        ready()
        val controller = Robolectric.buildActivity(QuranModeActivity::class.java).setup()
        shadowOf(Looper.getMainLooper()).idle()
        val screen = controller.get()
        screen.findViewById<View>(R.id.btnQuranIndex).performClick()
        shadowOf(Looper.getMainLooper()).idle()
        val started = shadowOf(screen).nextStartedActivity
        assertNotNull("the index link started nothing", started)
        assertEquals(QuranActivity::class.java.name, started!!.component?.className)
    }
}
