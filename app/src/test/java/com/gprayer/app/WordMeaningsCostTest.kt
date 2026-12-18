package com.gprayer.app

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.gprayer.app.core.Prefs
import com.gprayer.app.core.WordMeanings
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * SPEC: opening the verse panel is instant - the word meanings are split one file per surah,
 * so the panel parses that surah alone, and the books and the notice come from a file of their
 * own that the launch reads in the background.
 *
 * The millisecond budget here is a guard against the old behaviour (the whole pack parsed on
 * the panel's own turn), measured on the build machine: a surah file must stay far below it.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33])
class WordMeaningsCostTest {

    private lateinit var context: Context

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
        Prefs.init(context)
    }

    @Test
    fun thePanelReadsOneSurahNotTheWholeBook() {
        // The very first read is the expensive one: it also loads the books and the notice.
        val start = System.nanoTime()
        val fatiha = WordMeanings.forAyah(context, 1, 1)
        val firstMs = (System.nanoTime() - start) / 1_000_000
        println("WORDMEANINGS first verse = $firstMs ms")

        assertTrue("no explanation for 1:1", fatiha.isNotEmpty())
        assertTrue("a book has no title", fatiha.all { it.bookTitle.isNotBlank() })
        assertTrue("a book has no author", fatiha.all { it.author.isNotBlank() })
        assertTrue("the notice is empty", WordMeanings.notice(context).isNotBlank())
        assertTrue("the credit is empty", WordMeanings.credit(context).isNotBlank())
        assertTrue("the first read is too slow: $firstMs ms", firstMs < 400)

        // A second surah pays only for its own file, and the cache makes the repeat free.
        val start2 = System.nanoTime()
        WordMeanings.forAyah(context, 2, 255)
        val secondMs = (System.nanoTime() - start2) / 1_000_000
        println("WORDMEANINGS second surah = $secondMs ms")

        val start3 = System.nanoTime()
        repeat(20) { WordMeanings.forAyah(context, 1, 1) }
        val repeatMs = (System.nanoTime() - start3) / 1_000_000
        println("WORDMEANINGS twenty repeats = $repeatMs ms")

        assertTrue("a cached verse still costs: $repeatMs ms", repeatMs < 50)
    }
}
