package com.gprayer.app

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.gprayer.app.core.MushafLayout
import com.gprayer.app.core.QcfGlyphs
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** SPEC: the user's decision (20 Dec) - glyphs on the page font, words on the line table. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33], qualifiers = "ar-rEG-w411dp-h891dp-xxhdpi")
class QcfGlyphsTest {

    private val context: Context get() = ApplicationProvider.getApplicationContext()

    @Test
    fun aPageWithNoGlyphTableSaysSoInsteadOfGuessing() {
        assertFalse(QcfGlyphs.has(context, 999))
        assertNull(QcfGlyphs.words(context, 999))
        assertEquals(0, QcfGlyphs.count(context, 999))
    }

    @Test
    fun theLineTableCountsTheWordsOfTheTwoReferencePages() {
        val layout = MushafLayout.await(context)
        assertNotNull("the line table did not load", layout)
        assertEquals(11, layout!!.verseWordCount(27, 20))
        assertEquals(7, layout.verseWordCount(36, 22))
        assertEquals(15, layout.lineCount(378))
        assertEquals(15, layout.lineCount(441))
        var words378 = 0
        for (line in 0 until layout.lineCount(378)) words378 += layout.wordCount(378, line)
        var words441 = 0
        for (line in 0 until layout.lineCount(441)) words441 += layout.wordCount(441, line)
        assertTrue(words378 > 100)
        assertTrue(words441 > 100)
    }
}
