package com.gprayer.app.core

/**
 * SPEC: two facing pages — the pairing rules, kept out of the screen so they can be tested
 * without a device. The mushaf opens right to left, so page 1 is the first right-hand page
 * and a spread is (odd, odd + 1): 1–2, 3–4 … with a single page left in the last spread of
 * a 604-page book.
 */
object ReaderSpread {

    /** The first (right-hand) page of the spread at [position], counting from 0. */
    fun firstPage(position: Int): Int = position * 2 + 1

    /** Which spread a printed page falls in. */
    fun positionOf(page: Int): Int = (page - 1) / 2

    /** How many spreads a book of [pages] pages needs. */
    fun count(pages: Int): Int = (pages + 1) / 2
}
