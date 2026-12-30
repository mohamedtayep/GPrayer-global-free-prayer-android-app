package com.gprayer.app.core

import android.content.Context
import org.json.JSONObject

/**
 * SPEC: the word meanings sit inside the verse's own panel, one section under the commentary —
 * not a tappable word, so nothing competes with the verse's own touch.
 *
 * The shipped file carries the classical books' explanations of a verse's words, keyed by book.
 * The panel shows each book with its author, then the notice the file itself carries: the
 * explanation is quoted from the book and may run into the verses before it.
 *
 * SPEC: the launch and the panel are instant — the pack is split one file per surah, so opening
 * the panel parses that surah alone instead of the whole book. The books and the notice live in
 * a small file of their own, read once. Nothing here touches the network.
 */
data class WordMeaning(val bookId: String, val bookTitle: String, val author: String, val text: String)

object WordMeanings {

    private var meta: JSONObject? = null
    private var books: Map<String, Pair<String, String>>? = null
    private var ui: JSONObject? = null

    /** The surah files already parsed, by surah number. A surah is read once per launch. */
    private val surahCache = HashMap<Int, JSONObject>()

    private fun readMeta(context: Context): JSONObject? {
        meta?.let { return it }
        val loaded = try {
            JSONObject(Assets.unxz(context, "word_meanings/_ui.json.xz"))
        } catch (e: Exception) {
            null
        } ?: return null
        books = buildMap {
            val array = loaded.optJSONArray("books") ?: return@buildMap
            for (i in 0 until array.length()) {
                val book = array.optJSONObject(i) ?: continue
                put(book.optString("id"), book.optString("title_ar") to book.optString("author_ar"))
            }
        }
        ui = loaded.optJSONObject("ui")
        meta = loaded
        return loaded
    }

    /** One surah's entries. Small enough to parse on the panel's own turn. */
    private fun surah(context: Context, number: Int): JSONObject? {
        synchronized(surahCache) { surahCache[number]?.let { return it } }
        val parsed = try {
            JSONObject(Assets.unxz(context, String.format(java.util.Locale.ROOT, "word_meanings/%03d.json.xz", number)))
                .optJSONObject("ayahs")
        } catch (e: Exception) {
            null
        } ?: return null
        synchronized(surahCache) { surahCache[number] = parsed }
        return parsed
    }

    /**
     * Reads the small books-and-notice file ahead of the first panel, off the main thread, so
     * the very first tap on a verse never pays for it.
     */
    fun warm(context: Context) {
        Thread {
            readMeta(context)
        }.apply { isDaemon = true }.start()
    }

    fun title(context: Context): String =
        readMeta(context)?.let { ui?.optString("title_ar") }?.takeIf { it.isNotBlank() } ?: context.getString(com.gprayer.app.R.string.panel_words)

    fun notice(context: Context): String {
        readMeta(context)
        return ui?.optString("notice_ar").orEmpty()
    }

    fun credit(context: Context): String =
        readMeta(context)?.optString("credit_ar").orEmpty()

    /** The explanations recorded for one verse, in the file's own book order. */
    fun forAyah(context: Context, surahNumber: Int, ayah: Int): List<WordMeaning> {
        if (surahNumber !in 1..QuranMeta.SURAH_COUNT) return emptyList()
        val ayahs = surah(context, surahNumber) ?: return emptyList()
        val entry = ayahs.optJSONObject("$surahNumber:$ayah") ?: return emptyList()
        readMeta(context)
        val out = ArrayList<WordMeaning>()
        val keys = entry.keys()
        while (keys.hasNext()) {
            val id = keys.next()
            val text = entry.optString(id).trim()
            if (text.isEmpty()) continue
            val book = books?.get(id)
            out.add(
                WordMeaning(
                    bookId = id,
                    bookTitle = book?.first ?: "",
                    author = book?.second ?: "",
                    text = text
                )
            )
        }
        return out.sortedBy { it.bookId }
    }

    fun hasAyah(context: Context, surahNumber: Int, ayah: Int): Boolean =
        forAyah(context, surahNumber, ayah).isNotEmpty()
}
