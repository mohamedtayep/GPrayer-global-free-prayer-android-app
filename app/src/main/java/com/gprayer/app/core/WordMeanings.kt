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
 */
data class WordMeaning(val bookId: String, val bookTitle: String, val author: String, val text: String)

object WordMeanings {

    private var cache: JSONObject? = null
    private var books: Map<String, Pair<String, String>>? = null
    private var ui: JSONObject? = null

    private fun load(context: Context): JSONObject? {
        cache?.let { return it }
        return try {
            val root = JSONObject(Assets.unxz(context, "word_meanings.json.xz"))
            books = buildMap {
                val array = root.optJSONArray("books") ?: return@buildMap
                for (i in 0 until array.length()) {
                    val book = array.optJSONObject(i) ?: continue
                    put(book.optString("id"), book.optString("title_ar") to book.optString("author_ar"))
                }
            }
            ui = root.optJSONObject("ui")
            cache = root
            root
        } catch (e: Exception) {
            null
        }
    }

    fun title(context: Context): String =
        load(context)?.let { ui?.optString("title_ar") }?.takeIf { it.isNotBlank() } ?: "معاني الكلمات"

    fun notice(context: Context): String =
        load(context)?.let { ui?.optString("notice_ar") }.orEmpty()

    fun credit(context: Context): String =
        load(context)?.optString("credit_ar").orEmpty()

    /** The explanations recorded for one verse, in the file's own book order. */
    fun forAyah(context: Context, surah: Int, ayah: Int): List<WordMeaning> {
        val root = load(context) ?: return emptyList()
        val ayahs = root.optJSONObject("ayahs") ?: return emptyList()
        val entry = ayahs.optJSONObject("$surah:$ayah") ?: return emptyList()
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

    fun hasAyah(context: Context, surah: Int, ayah: Int): Boolean = forAyah(context, surah, ayah).isNotEmpty()
}
