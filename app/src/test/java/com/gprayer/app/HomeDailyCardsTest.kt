package com.gprayer.app

import android.content.Intent
import android.view.View
import android.widget.TextView
import com.gprayer.app.core.Prefs
import com.gprayer.app.ui.MainActivity
import com.gprayer.app.ui.QuranReaderActivity
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

/**
 * The two cards the user missed under the times, and the tap that used to close the app.
 *
 * «آية اليوم» and «وردك النهاردة» went away with the v19 home screen. They are back under the
 * times, and each one opens what it names without taking the app down.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33])
class HomeDailyCardsTest {

    @Test
    fun theAyahCardShowsUnderTheTimesAndOpensTheVerse() {
        val a = Robolectric.buildActivity(MainActivity::class.java).setup().get()
        val card = a.findViewById<View>(R.id.ayahCard)
        assertEquals("the ayah card must be on the screen", View.VISIBLE, card.visibility)
        assertTrue("the card carries the verse itself",
            a.findViewById<TextView>(R.id.ayahCardText).text.toString().length > 5)
        assertTrue("the card names the surah and the verse",
            a.findViewById<TextView>(R.id.ayahCardRef).text.toString().isNotEmpty())

        card.performClick()
        val next: Intent = shadowOf(a).nextStartedActivity
        assertNotNull("tapping the card must open the reader", next)
        assertEquals(QuranReaderActivity::class.java.name, next.component?.className)
        assertTrue("the reader opens on that verse", next.hasExtra(QuranReaderActivity.EXTRA_AYAH))
        assertTrue("and on its surah", next.hasExtra(QuranReaderActivity.EXTRA_SURAH))
    }

    @Test
    fun theWirdCardShowsOnlyWithAPageAndOpensIt() {
        Prefs.continuePage = 0
        var a = Robolectric.buildActivity(MainActivity::class.java).setup().get()
        assertEquals("no page, no card", View.GONE, a.findViewById<View>(R.id.wirdCard).visibility)

        Prefs.continuePage = 42
        a = Robolectric.buildActivity(MainActivity::class.java).setup().get()
        val card = a.findViewById<View>(R.id.wirdCard)
        assertEquals(View.VISIBLE, card.visibility)
        card.performClick()
        val next: Intent = shadowOf(a).nextStartedActivity
        assertEquals(QuranReaderActivity::class.java.name, next.component?.className)
        assertEquals(42, next.getIntExtra(QuranReaderActivity.EXTRA_PAGE, 0))
    }

    @Test
    fun theReaderOpensOnTheVerseWithoutDying() {
        val intent = Intent(
            org.robolectric.RuntimeEnvironment.getApplication(),
            QuranReaderActivity::class.java
        ).putExtra(QuranReaderActivity.EXTRA_SURAH, 2)
            .putExtra(QuranReaderActivity.EXTRA_AYAH, 255)
        val reader = Robolectric.buildActivity(QuranReaderActivity::class.java, intent).setup().get()
        assertTrue("the reader stays open on a verse it was handed", !reader.isFinishing)
    }
}
