package com.gprayer.app.core

import android.content.Context

/**
 * The Quran text, read from the bundled Tanzil "simple" file (CC BY, verbatim).
 * File format, one line per ayah: sura|aya|text
 */
object QuranRepository {

    private var surahs: Array<Array<String>>? = null

    /**
     * SPEC: the text folded once, so a keystroke is a scan and not 6,236 normalisations. The
     * fold is [AppIndex.normalize]: diacritics, alef forms, taa marbuta and alef maqsura all
     * come down to one letter, so "الرحمن" finds "الرَّحْمَنِ" and "الصلاه" finds "الصلاة".
     */
    private var foldedCache: Array<Array<String>>? = null

    private fun load(context: Context): Array<Array<String>> {
        surahs?.let { return it }
        val data = Array(QuranMeta.SURAH_COUNT) { arrayOfNulls<String>(QuranMeta.ayahCounts[it]) }
        context.resources.openRawResource(com.gprayer.app.R.raw.quran_simple).bufferedReader().useLines { lines ->
            for (line in lines) {
                if (line.isEmpty()) continue
                val first = line.indexOf('|')
                if (first <= 0) continue
                val second = line.indexOf('|', first + 1)
                if (second <= 0) continue
                val sura = line.substring(0, first).toIntOrNull() ?: continue
                val aya = line.substring(first + 1, second).toIntOrNull() ?: continue
                if (sura < 1 || sura > QuranMeta.SURAH_COUNT) continue
                val row = data[sura - 1]
                if (aya < 1 || aya > row.size) continue
                row[aya - 1] = line.substring(second + 1)
            }
        }
        @Suppress("UNCHECKED_CAST")
        val filled = Array(QuranMeta.SURAH_COUNT) { index ->
            Array(QuranMeta.ayahCounts[index]) { i -> data[index][i] ?: "" }
        }
        surahs = filled
        return filled
    }

    fun surah(context: Context, surah: Int): List<String> {
        if (surah < 1 || surah > QuranMeta.SURAH_COUNT) return emptyList()
        return load(context)[surah - 1].toList()
    }

    fun ayah(context: Context, surah: Int, ayah: Int): String {
        val list = surah(context, surah)
        return list.getOrElse(ayah - 1) { "" }
    }

    private fun folded(context: Context): Array<Array<String>> {
        foldedCache?.let { return it }
        val all = load(context)
        val out = Array(all.size) { s -> Array(all[s].size) { a -> AppIndex.normalize(all[s][a]) } }
        foldedCache = out
        return out
    }

    /** Searches the whole text. Diacritics are ignored, so "الرحمن" finds "الرَّحْمَنِ". */
    fun search(context: Context, query: String, limit: Int = 80): List<Triple<Int, Int, String>> {
        val needle = AppIndex.normalize(query)
        if (needle.length < 2) return emptyList()
        val out = ArrayList<Triple<Int, Int, String>>()
        val all = load(context)
        val cache = folded(context)
        for (surah in 0 until QuranMeta.SURAH_COUNT) {
            val ayahs = all[surah]
            val foldedRow = cache[surah]
            for (index in ayahs.indices) {
                if (foldedRow[index].contains(needle)) {
                    out.add(Triple(surah + 1, index + 1, ayahs[index]))
                    if (out.size >= limit) return out
                }
            }
        }
        return out
    }

    /** Position of a juz start as (surah, ayah), both 1-based. */
    fun juzStart(juz: Int): Pair<Int, Int> {
        val index = (juz - 1).coerceIn(0, QuranMeta.JUZ_COUNT - 1)
        return QuranMeta.juzSurah[index] to QuranMeta.juzAyah[index]
    }

    /** Position of a hizb start as (surah, ayah), both 1-based. */
    fun hizbStart(hizb: Int): Pair<Int, Int> {
        val index = (hizb - 1).coerceIn(0, QuranMeta.HIZB_COUNT - 1)
        return QuranMeta.hizbSurah[index] to QuranMeta.hizbAyah[index]
    }

    /** Position of a quarter (rub) start as (surah, ayah), both 1-based. */
    fun rubStart(rub: Int): Pair<Int, Int> {
        val index = (rub - 1).coerceIn(0, QuranMeta.RUB_COUNT - 1)
        return QuranMeta.rubSurah[index] to QuranMeta.rubAyah[index]
    }

    /**
     * Tanzil's text prefixes the basmala to the first ayah of every surah except
     * Al-Fatiha (where it is ayah 1) and At-Tawba (which has none). The reader shows
     * the basmala as a heading, so it is removed from the ayah here — display only,
     * the bundled file is untouched.
     */
    fun stripBasmala(context: Context, surah: Int, ayah: Int, text: String): String {
        if (surah == 1 || surah == 9 || ayah != 1) return text
        val basmala = ayah(context, 1, 1)
        if (basmala.isNotEmpty() && text.startsWith(basmala)) {
            return text.substring(basmala.length).trimStart()
        }
        return text
    }

    /** Arabic-Indic ayah marker, as printed in a mushaf. */
    fun ayahMarker(number: Int): String {
        val digits = number.toString().map { if (it in '0'..'9') ('٠'.code + (it - '0')).toChar() else it }
        return " \u06DD" + String(digits.toCharArray()) + "\u06DE"
    }
}
