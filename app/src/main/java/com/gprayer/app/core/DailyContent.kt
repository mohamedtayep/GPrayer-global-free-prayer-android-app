package com.gprayer.app.core

import android.content.Context
import java.time.LocalDate

/** One ayah and one hadith for the day, picked from the bundled data. */
object DailyContent {

    data class Ayah(val surah: Int, val number: Int, val text: String)
    data class Hadith(val book: String, val bookName: String, val chapter: Int, val number: Int, val text: String)

    private val BOOKS = listOf("bukhari", "muslim", "abudawud", "tirmidhi", "nasai", "ibnmajah")

    /**
     * The day's verse as a reference: date in, surah and ayah out, no text read at all.
     * A broadcast that must answer inside ten seconds can ask this and decide whether it can
     * afford the text; the pick itself stays one formula in one place.
     */
    fun ayahRefOfDay(date: LocalDate = LocalDate.now()): Pair<Int, Int> {
        val total = QuranMeta.ayahCounts.sum()
        var index = (date.toEpochDay() % total).toInt()
        if (index < 0) index += total
        var surah = 1
        while (index >= QuranMeta.ayahCounts[surah - 1]) {
            index -= QuranMeta.ayahCounts[surah - 1]
            surah += 1
        }
        return surah to index + 1
    }

    fun ayahOfDay(context: Context, date: LocalDate = LocalDate.now()): Ayah? = try {
        val (surah, ayah) = ayahRefOfDay(date)
        val text = QuranRepository.ayah(context, surah, ayah)
        if (text.isBlank()) null else Ayah(surah, ayah, text)
    } catch (e: Exception) {
        null
    }

    fun hadithOfDay(context: Context, date: LocalDate = LocalDate.now()): Hadith? = try {
        val book = BOOKS[(date.toEpochDay() % BOOKS.size).toInt()]
        val collections = HadithRepository.collections(context)
        val collection = collections.firstOrNull { it.key == book }
        if (collection == null || collection.chapters.isEmpty()) {
            null
        } else {
            val chapters = collection.chapters
            val chapter = chapters[(date.toEpochDay() / BOOKS.size % chapters.size).toInt()]
            val rows = HadithRepository.hadiths(context, book, chapter.id)
            if (rows.isEmpty()) {
                null
            } else {
                val (number, text) = rows[(date.toEpochDay() / (BOOKS.size * chapters.size) % rows.size).toInt()]
                Hadith(book, collection.name, chapter.id, number, text)
            }
        }
    } catch (e: Exception) {
        null
    }
}
