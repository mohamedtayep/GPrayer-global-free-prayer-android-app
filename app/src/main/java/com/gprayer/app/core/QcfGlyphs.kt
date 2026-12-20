package com.gprayer.app.core

import android.content.Context
import org.json.JSONObject

/**
 * SPEC: the user's decision (20 Dec) - the page is set in its own QCF V2 font, and on that font
 * every word is one glyph. The table beside the fonts carries, for every word of every page: the
 * glyph, the printed line it sits on, and the Unicode text the word actually says. The Unicode
 * half is what copy, search and a screen reader read; the glyph is what is drawn.
 *
 * Shape of `assets/content/qcf_glyphs.json.xz`:
 * {"pages": {"378": {"lines": 15, "words": [["<glyph>", 3, "<text>", 0, 27, 14], ...]}}}
 * kind 0 is a word, 1 is an end-of-ayah mark (no text of its own).
 *
 * Without the table a page is not drawn in a page font at all: [has] answers false and the reader
 * shows the Unicode page.
 */
data class QcfWord(
    val glyph: String,
    val line: Int,
    val text: String,
    val marker: Boolean,
    val surah: Int,
    val ayah: Int
)

object QcfGlyphs {

    private const val ASSET = "qcf_glyphs.json.xz"

    private var pages: Map<Int, List<QcfWord>>? = null
    private var lineCounts: Map<Int, Int>? = null
    private val loaded = HashMap<Int, List<QcfWord>?>()

    private fun table(context: Context): Map<Int, List<QcfWord>>? {
        pages?.let { return it }
        val out = HashMap<Int, List<QcfWord>>(604)
        val counts = HashMap<Int, Int>(604)
        try {
            val root = JSONObject(Assets.unxz(context, ASSET))
            val list = root.optJSONObject("pages") ?: return null
            for (key in list.keys()) {
                val page = key.toIntOrNull() ?: continue
                if (page !in 1..604) continue
                val entry = list.optJSONObject(key) ?: continue
                counts[page] = entry.optInt("lines", 15)
                val array = entry.optJSONArray("words") ?: continue
                val words = ArrayList<QcfWord>(array.length())
                for (i in 0 until array.length()) {
                    val row = array.optJSONArray(i) ?: continue
                    val glyph = row.optString(0, "")
                    if (glyph.isEmpty()) continue
                    words.add(
                        QcfWord(
                            glyph = glyph,
                            line = row.optInt(1, 0),
                            text = row.optString(2, ""),
                            marker = row.optInt(3, 0) == 1,
                            surah = row.optInt(4, 0),
                            ayah = row.optInt(5, 0)
                        )
                    )
                }
                if (words.isNotEmpty()) out[page] = words
            }
        } catch (e: Exception) {
            return null
        }
        pages = out
        lineCounts = counts
        return out
    }

    fun has(context: Context, page: Int): Boolean = words(context, page) != null

    /** The page's words in reading order, or null when the table does not cover the page. */
    fun words(context: Context, page: Int): List<QcfWord>? {
        if (loaded.containsKey(page)) return loaded[page]
        val list = table(context)?.get(page)?.takeIf { it.isNotEmpty() }
        loaded[page] = list
        return list
    }

    /** How many printed lines the page has, from the table (fifteen on almost every page). */
    fun lines(context: Context, page: Int): Int {
        table(context)
        return lineCounts?.get(page)?.takeIf { it in 1..20 } ?: 15
    }

    fun count(context: Context, page: Int): Int = words(context, page)?.size ?: 0

    fun forget() {
        pages = null
        lineCounts = null
        loaded.clear()
    }
}
