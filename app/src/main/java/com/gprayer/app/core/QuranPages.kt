package com.gprayer.app.core

import android.content.Context
import org.json.JSONArray
import java.io.ByteArrayOutputStream
import java.util.zip.GZIPInputStream

/**
 * The 604 pages of the Madani mushaf as page boundaries: which surah and ayah each
 * page starts at. The boundaries come from the Tanzil project's page data, which is
 * credited in "عن التطبيق" as its terms require.
 *
 * The asset is optional on purpose: if it is missing the reader simply stays in the
 * continuous mode, so nothing breaks.
 */
object QuranPages {

    const val PAGE_COUNT = 604

    private var cached: IntArray? = null
    private var loaded = false

    /** start[page] = surah * 1000 + ayah of the first verse on that page (1-based pages). */
    private fun starts(context: Context): IntArray? {
        if (loaded) return cached
        loaded = true
        cached = try {
            // The build tools unpack .gz assets, so the packaged file is plain JSON.
            val text = try {
                context.assets.open("content/mushaf_pages.json").bufferedReader().use { it.readText() }
            } catch (e: Exception) {
                GZIPInputStream(context.assets.open("content/mushaf_pages.json.gz")).use { input ->
                    val out = ByteArrayOutputStream()
                    input.copyTo(out)
                    out.toString("UTF-8")
                }
            }
            val array = JSONArray(text)
            val result = IntArray(PAGE_COUNT + 2)
            for (i in 0 until array.length()) {
                val row = array.getJSONArray(i)
                val page = row.getInt(0)
                if (page in 1..PAGE_COUNT) {
                    result[page] = row.getInt(1) * 1000 + row.getInt(2)
                }
            }
            // The page after the last one ends the mushaf.
            result[PAGE_COUNT + 1] = 115 * 1000
            result
        } catch (e: Exception) {
            null
        }
        return cached
    }

    fun available(context: Context): Boolean = starts(context) != null

    /** The page a given verse sits on, or 1 when the data is missing. */
    fun pageOf(context: Context, surah: Int, ayah: Int): Int {
        val data = starts(context) ?: return 1
        val key = surah * 1000 + ayah
        var page = 1
        for (p in 1..PAGE_COUNT) {
            if (data[p] != 0 && data[p] <= key) page = p else if (data[p] != 0) break
        }
        return page
    }

    /** First and last verse on a page: (surah, ayah) pairs. */
    fun rangeOf(context: Context, page: Int): Pair<Pair<Int, Int>, Pair<Int, Int>>? {
        val data = starts(context) ?: return null
        if (page < 1 || page > PAGE_COUNT) return null
        val start = data[page]
        if (start == 0) return null
        var next = 0
        for (p in page + 1..PAGE_COUNT + 1) {
            if (data[p] != 0) {
                next = data[p]
                break
            }
        }
        val first = start / 1000 to start % 1000
        val endKey = if (next == 0) 115 * 1000 else next - 1
        return first to (endKey / 1000 to endKey % 1000)
    }

    /** Surah that a page belongs to, for the page header. */
    fun surahOfPage(context: Context, page: Int): Int = rangeOf(context, page)?.first?.first ?: 1

    /**
     * The juz a page belongs to: the last juz whose own first verse is on or before the page's
     * first verse. Comparing surahs alone put every page of al-Baqarah in the second juz.
     */
    fun juzOfPage(context: Context, page: Int): Int {
        val first = rangeOf(context, page)?.first ?: return 1
        val key = first.first * 1000 + first.second
        var juz = 1
        for (j in 0 until QuranMeta.JUZ_COUNT) {
            if (QuranMeta.juzSurah[j] * 1000 + QuranMeta.juzAyah[j] <= key) juz = j + 1
        }
        return juz
    }

    /** The page each juz starts on, for the shelf and for the test that guards the table. */
    fun juzStartPage(context: Context, juz: Int): Int {
        if (juz !in 1..QuranMeta.JUZ_COUNT) return 1
        return pageOf(context, QuranMeta.juzSurah[juz - 1], QuranMeta.juzAyah[juz - 1])
    }
}
