package com.gprayer.app

import com.gprayer.app.core.ReaderSpread
import org.junit.Assert.assertEquals
import org.junit.Test

/**
 * SPEC: two facing pages — a spread is a right-hand odd page and the page after it, and the
 * 604-page mushaf leaves a single page in the last spread.
 */
class ReaderSpreadTest {

    @Test
    fun theFirstSpreadIsPagesOneAndTwo() {
        assertEquals(1, ReaderSpread.firstPage(0))
        assertEquals(0, ReaderSpread.positionOf(1))
        assertEquals(0, ReaderSpread.positionOf(2))
    }

    @Test
    fun everyPrintedPageKeepsItsOwnSpread() {
        assertEquals(301, ReaderSpread.positionOf(603))
        assertEquals(301, ReaderSpread.positionOf(604))
        assertEquals(603, ReaderSpread.firstPage(301))
    }

    @Test
    fun theLastSpreadCarriesTheSingleLastPage() {
        assertEquals(302, ReaderSpread.count(604))
        assertEquals(605, ReaderSpread.firstPage(302))
    }
}
