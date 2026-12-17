package com.gprayer.app.core

import android.content.Context

/**
 * Where the reader stopped, in one place.
 *
 * The reader, the khatma plan and the memorisation screen all ask the same question -
 * "where am I in the mushaf?" - so they all read and write here. The values are the ones
 * the reader already kept (quranBookmarkSurah/Ayah and quranLastPage), so the reader keeps
 * working unchanged, and one timestamp key rides along so the app can tell how old the
 * position is.
 *
 * SPEC: day 3 - last reading position shared by the khatma and the reader.
 */
data class ReadingSpot(
    val surah: Int,
    val ayah: Int,
    val page: Int,
    val at: Long
)

object ReadingPosition {

    /** When the position was last written. The reader's own keys carry no time. */
    private const val K_AT = "reading_position_at"

    fun get(context: Context): ReadingSpot? {
        Prefs.init(context)
        val surah = Prefs.quranBookmarkSurah
        if (surah !in 1..QuranMeta.SURAH_COUNT) return null
        val total = QuranMeta.ayahCounts[surah - 1]
        val ayah = Prefs.quranBookmarkAyah.coerceIn(1, total)
        val page = Prefs.quranLastPage.takeIf { it in 1..QuranPages.PAGE_COUNT } ?: 0
        val at = Prefs.cache().getLong(K_AT, 0L)
        return ReadingSpot(surah, ayah, page, at)
    }

    /** Remembers a stop. [page] is filled in from the mushaf when the caller does not know it. */
    fun set(context: Context, surah: Int, ayah: Int, page: Int = 0, now: Long = System.currentTimeMillis()) {
        if (surah !in 1..QuranMeta.SURAH_COUNT) return
        Prefs.init(context)
        val total = QuranMeta.ayahCounts[surah - 1]
        val safeAyah = ayah.coerceIn(1, total)
        Prefs.quranBookmarkSurah = surah
        Prefs.quranBookmarkAyah = safeAyah
        if (page in 1..QuranPages.PAGE_COUNT) Prefs.quranLastPage = page
        Prefs.cache().edit().putLong(K_AT, now).apply()
    }

    fun clear(context: Context) {
        Prefs.init(context)
        Prefs.quranBookmarkSurah = 0
        Prefs.quranBookmarkAyah = 1
        Prefs.cache().edit().remove(K_AT).apply()
    }

    fun pageOf(context: Context, surah: Int, ayah: Int): Int =
        QuranPages.pageOf(context, surah, ayah)

    /** The ayah after this one, crossing into the next surah at the end of a surah. */
    fun next(surah: Int, ayah: Int): Pair<Int, Int> {
        val s = surah.coerceIn(1, QuranMeta.SURAH_COUNT)
        val total = QuranMeta.ayahCounts[s - 1]
        if (ayah < total) return s to ayah + 1
        return if (s < QuranMeta.SURAH_COUNT) s + 1 to 1 else s to total
    }

    /** The ayah before this one, crossing back into the previous surah. */
    fun previous(surah: Int, ayah: Int): Pair<Int, Int> {
        val s = surah.coerceIn(1, QuranMeta.SURAH_COUNT)
        if (ayah > 1) return s to ayah - 1
        return if (s > 1) s - 1 to QuranMeta.ayahCounts[s - 2] else s to 1
    }

    /** How many ayahs lie between two spots, counting both ends. Used for a khatma portion. */
    fun countBetween(from: Pair<Int, Int>, to: Pair<Int, Int>): Int {
        val a = indexOf(from.first, from.second)
        val b = indexOf(to.first, to.second)
        return if (b >= a) b - a + 1 else 0
    }

    /**
     * Every ayah from one spot to another, inclusive, in mushaf order. Returns an empty
     * list when the target is behind the start; callers treat that as "wrap around", which
     * the khatma does on its own terms rather than silently here.
     */
    fun between(from: Pair<Int, Int>, to: Pair<Int, Int>, limit: Int = 6236): List<Pair<Int, Int>> {
        val a = indexOf(from.first, from.second)
        val b = indexOf(to.first, to.second)
        if (b < a) return emptyList()
        val out = ArrayList<Pair<Int, Int>>((b - a + 1).coerceAtMost(limit))
        var i = a
        while (i <= b && out.size < limit) {
            out.add(at(i))
            i++
        }
        return out
    }

    /** The ayah's number across the whole mushaf, 1-based. */
    fun indexOf(surah: Int, ayah: Int): Int {
        val s = surah.coerceIn(1, QuranMeta.SURAH_COUNT)
        var n = 0
        for (i in 0 until s - 1) n += QuranMeta.ayahCounts[i]
        return n + ayah.coerceIn(1, QuranMeta.ayahCounts[s - 1])
    }

    /** The inverse of [indexOf]. */
    fun at(index: Int): Pair<Int, Int> {
        var left = index.coerceIn(1, 6236)
        for (s in 1..QuranMeta.SURAH_COUNT) {
            val count = QuranMeta.ayahCounts[s - 1]
            if (left <= count) return s to left
            left -= count
        }
        return QuranMeta.SURAH_COUNT to QuranMeta.ayahCounts[QuranMeta.SURAH_COUNT - 1]
    }

    /** Total ayahs in the mushaf, the denominator of any reading progress. */
    const val TOTAL_AYAHS = 6236
}
