package com.gprayer.app

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.gprayer.app.core.Prefs
import com.gprayer.app.core.WordMeanings
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * SPEC: the word meanings come from the shipped classical books, in the verse's own panel,
 * with the notice the file carries about what the text is and how far it reaches.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33])
class WordMeaningsTest {

    private fun context(): Context {
        val context = ApplicationProvider.getApplicationContext<Context>()
        Prefs.init(context)
        return context
    }

    @Test
    fun aVerseWithMeaningsReturnsThemWithTheirBooks() {
        val context = context()
        val meanings = WordMeanings.forAyah(context, 2, 255)
        assertTrue("no meanings for 2:255", meanings.isNotEmpty())
        assertTrue("a meaning has no text", meanings.all { it.text.isNotBlank() })
        assertTrue("no book is named", meanings.any { it.bookTitle.isNotBlank() })
    }

    @Test
    fun theSectionCarriesItsTitleAndItsNotice() {
        val context = context()
        assertTrue(WordMeanings.title(context).isNotBlank())
        assertTrue("the notice is missing", WordMeanings.notice(context).isNotBlank())
    }

    @Test
    fun theQuranIsCoveredFarBeyondOneVerse() {
        val context = context()
        var covered = 0
        for (surah in 1..10) {
            val count = com.gprayer.app.core.QuranMeta.ayahCounts[surah - 1]
            for (ayah in 1..count) if (WordMeanings.hasAyah(context, surah, ayah)) covered++
        }
        assertTrue("almost nothing is covered: $covered verses in the first ten surahs", covered > 100)
    }
}
