package com.gprayer.app.core

import android.content.Context
import java.time.LocalDate

/**
 * The ayah of the day, read once and kept for the day.
 *
 * The pick is [DailyContent.ayahRefOfDay]: a fixed walk of the mushaf by date, so the same day
 * gives the same ayah on every launch and on every phone - never a random one, and never one
 * that has to be fetched.
 *
 * The text is the app's own Uthmani edition ([QuranDisplay]), the same text the reader draws;
 * the basmala is trimmed off the first ayah of a surah exactly as the reader trims it. Reading
 * 6,236 ayahs costs more than a frame, so [get] is called off the main thread, and a caller with
 * a deadline (the daily broadcast) asks [getIfWarm] first and comes back later if it must.
 *
 * The cache is one immutable snapshot behind a volatile field, so a reader thread can never see
 * yesterday's verse with today's date.
 */
object DailyAyah {

    data class Verse(val surah: Int, val ayah: Int, val text: String)

    private data class Cached(val day: Long, val verse: Verse)

    @Volatile private var cached: Cached? = null

    /** The ayah already read for [date], or null while it still has to be read. */
    fun peek(date: LocalDate = LocalDate.now()): Verse? =
        cached?.takeIf { it.day == date.toEpochDay() }?.verse

    /**
     * The ayah only when the mushaf is already in memory. A broadcast that has ten seconds
     * cannot pay for the first read, so it uses this and schedules a retry instead.
     */
    fun getIfWarm(context: Context, date: LocalDate = LocalDate.now()): Verse? {
        peek(date)?.let { return it }
        if (!QuranDisplay.isWarm()) return null
        return get(context, date)
    }

    /** Reads the ayah for [date] and keeps it. Null when the bundled text is unavailable. */
    fun get(context: Context, date: LocalDate = LocalDate.now()): Verse? {
        peek(date)?.let { return it }
        val (surah, ayah) = DailyContent.ayahRefOfDay(date)
        val text = textOf(context, surah, ayah) ?: return null
        val found = Verse(surah, ayah, text)
        cached = Cached(date.toEpochDay(), found)
        return found
    }

    /** The reader's text first; the simple edition is only a fallback when the asset is absent. */
    private fun textOf(context: Context, surah: Int, ayah: Int): String? {
        val uthmani = try {
            QuranDisplay.ayah(context, surah, ayah)
        } catch (e: Exception) {
            ""
        }
        val text = if (uthmani.isBlank()) {
            try {
                QuranRepository.ayah(context, surah, ayah)
            } catch (e: Exception) {
                ""
            }
        } else {
            try {
                QuranDisplay.stripBasmala(context, surah, ayah, uthmani)
            } catch (e: Exception) {
                uthmani
            }
        }
        return text.takeIf { it.isNotBlank() }
    }
}
