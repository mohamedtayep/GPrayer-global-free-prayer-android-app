package com.gprayer.app

import com.gprayer.app.core.DhikrItem
import com.gprayer.app.core.TasbihSession
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** The counter follows the dhikr's own repeat and walks the chapter; no screen needed. */
class TasbihSessionTest {

    private val items = listOf(
        DhikrItem(3, "الأول"),
        DhikrItem(1, "الثاني"),
        DhikrItem(2, "الثالث")
    )

    @Test
    fun aDhikrIsDoneAtItsOwnRepeatAndThenTheNextOneIsOnScreen() {
        val session = TasbihSession(27, items)
        assertEquals("الأول", session.text)
        assertEquals(3, session.target)

        assertFalse(session.tap())
        assertFalse(session.tap())
        assertEquals(2, session.done)
        assertTrue("the third tap should finish the dhikr", session.tap())
        assertEquals("الثاني", session.text)
        assertEquals(0, session.done)
        assertEquals(1, session.target)
    }

    @Test
    fun theLastDhikrEndsTheChapterInsteadOfWrappingRound() {
        val session = TasbihSession(27, items, startIndex = 2)
        assertEquals("الثالث", session.text)
        session.tap()
        assertTrue(session.tap())
        assertTrue(session.finished)
        assertEquals("الثالث", session.text)
        assertFalse("a finished chapter takes no more taps", session.tap())
    }

    @Test
    fun aRepeatOfZeroStillMeansOnce() {
        val session = TasbihSession(27, listOf(DhikrItem(0, "واحد")))
        assertEquals(1, session.target)
        assertTrue(session.tap())
        assertTrue(session.finished)
    }
}
