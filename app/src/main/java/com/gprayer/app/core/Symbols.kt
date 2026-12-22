package com.gprayer.app.core

/**
 * The approved icon set: Material Symbols outlined, weight 400. Every code here must exist in the
 * bundled face `assets/fonts/MaterialSymbolsIcons.ttf`; SymbolIconsTest fails the build otherwise,
 * because a code the face lacks draws an empty box instead of an icon.
 */
object Symbols {
    const val MENU_BOOK = 0xEA19
    const val TRANSLATE = 0xE8E2
    const val ABC = 0xEB94
    const val INFO = 0xE88E
    const val PALETTE = 0xE40A
    const val HEADPHONES = 0xF01F
    const val BOOKMARK = 0xE8E7
    const val TUNE = 0xE429
    const val SCHOOL = 0xE80C
    const val CALENDAR_MONTH = 0xEBCC

    // added in 1.0.49 for the verse sheet's six actions
    const val CLOSE = 0xE5CD
    const val EDIT_NOTE = 0xE745
    const val CONTENT_COPY = 0xE14D
    const val SHARE = 0xE80D

    /** Every code the app draws, so a test can check them against the face in one pass. */
    val ALL = intArrayOf(
        MENU_BOOK, TRANSLATE, ABC, INFO, PALETTE,
        HEADPHONES, BOOKMARK, TUNE, SCHOOL, CALENDAR_MONTH,
        CLOSE, EDIT_NOTE, CONTENT_COPY, SHARE
    )
}
