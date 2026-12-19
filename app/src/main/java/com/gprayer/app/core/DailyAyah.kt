package com.gprayer.app.core

import android.content.Context
import java.time.LocalDate

/**
 * The ayah of the day, read once and kept for the day.
 *
 * The pick is [DailyContent.ayahOfDay]: a fixed walk of the mushaf by date, so the same day
 * gives the same ayah on every launch and on every phone - never a random one, and never one
 * that has to be fetched.
 *
 * The text is the app's own Uthmani edition ([QuranDisplay]), the same text the reader draws;
 * the basmala is trimmed off the first ayah of a surah exactly as the reader trims it. Reading
 * 6,236 ayahs costs more than a frame, so [get] is called off the main thread and its result is
 * kept until the day changes.
 */
object DailyAyah {

    data class Verse(val surah: Int, val ayah: Int, val text: String)

    private var day = Long.MIN_VALUE
    private var verse: Verse? = null

    /** The ayah already read for [date], or null while it still has to be read. */
    fun peek(date: LocalDate = LocalDate.now()): Verse? =
        verse?.takeIf { day == date.toEpochDay() }

    /** Reads the ayah for [date] and keeps it. Null when the bundled text is unavailable. */
    @Synchronized
    fun get(context: Context, date: LocalDate = LocalDate.now()): Verse? {
        peek(date)?.let { return it }
        val picked = DailyContent.ayahOfDay(context, date) ?: return null
        val uthmani = try {
            QuranDisplay.ayah(context, picked.surah, picked.number)
        } catch (e: Exception) {
            ""
        }
        val text = if (uthmani.isBlank()) {
            picked.text
        } else {
            try {
                QuranDisplay.stripBasmala(context, picked.surah, picked.number, uthmani)
            } catch (e: Exception) {
                uthmani
            }
        }
        if (text.isBlank()) return null
        val found = Verse(picked.surah, picked.number, text)
        day = date.toEpochDay()
        verse = found
        return found
    }
}
