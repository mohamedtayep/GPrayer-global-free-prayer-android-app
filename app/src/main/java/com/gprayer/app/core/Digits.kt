package com.gprayer.app.core

/**
 * The one way the app writes numbers: Latin digits (5:12, 1448, 85).
 *
 * The prayer times, the month table and the widget already used Latin digits because
 * they come from date formatters pinned to a Latin-digit locale, while the newer
 * screens printed Arabic-Indic digits, so one screen could show ٥:١٢ and the next 5:12.
 * Latin wins: it matches the times and reads cleanly at the small sizes these screens use.
 */
object Digits {
    fun of(number: Int): String = number.toString()
}
