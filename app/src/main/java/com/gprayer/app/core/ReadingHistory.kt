package com.gprayer.app.core

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject

/**
 * SPEC: reader v19 — bookmarks carry a colour and a label.
 * One remembered place in the mushaf.
 */
data class ReadingMark(
    val surah: Int,
    val ayah: Int,
    val time: Long,
    val page: Int = 0,
    /** One of [MARK_COLORS]; brass is the default a plain mark gets. */
    val color: Int = COLOR_BRASS,
    /** One of [MARK_LABELS], or "" for an unlabelled mark. */
    val label: String = ""
) {
    companion object {
        // tokens.json → bookmarks colours
        const val COLOR_BRASS = 0xFFB08A3E.toInt()
        const val COLOR_GREEN = 0xFF4E6A5A.toInt()
        const val COLOR_BLUE = 0xFF62A8DB.toInt()
        const val COLOR_RED = 0xFFC0563F.toInt()

        val MARK_COLORS = listOf(COLOR_BRASS, COLOR_GREEN, COLOR_BLUE, COLOR_RED)

        /** Label keys; the strings live in the resources (tadabbur / wird / murajaa). */
        val MARK_LABELS = listOf("tadabbur", "wird", "murajaa", "break")

        fun labelKey(label: String): String = if (label in MARK_LABELS) label else ""
    }
}

/**
 * SPEC: the user's decision (20 Dec) - a page is a place of its own: it can be saved without a
 * verse under the finger, listed beside the verse marks, and gone back to in one tap.
 */
data class PageBookmark(val page: Int, val time: Long)

/**
 * Reading positions and manual bookmarks, stored on the device only.
 * The log keeps the latest stops; bookmarks stay until the reader removes them.
 */
object ReadingHistory {

    private const val KEY_LOG = "reading_log"
    private const val KEY_MARKS = "reading_marks"
    private const val KEY_PAGES = "reading_page_marks"
    private const val MAX_LOG = 60
    private const val MAX_PAGES = 200

    fun record(context: Context, surah: Int, ayah: Int) {
        if (surah < 1 || ayah < 1) return
        val list = read(context, KEY_LOG).filterNot { it.surah == surah && it.ayah == ayah }.toMutableList()
        list.add(0, ReadingMark(surah, ayah, System.currentTimeMillis()))
        write(context, KEY_LOG, list.take(MAX_LOG))
        Prefs.quranBookmarkSurah = surah
        Prefs.quranBookmarkAyah = ayah
    }

    fun log(context: Context): List<ReadingMark> = read(context, KEY_LOG)

    fun marks(context: Context): List<ReadingMark> = read(context, KEY_MARKS)

    fun addMark(
        context: Context,
        surah: Int,
        ayah: Int,
        color: Int = ReadingMark.COLOR_BRASS,
        label: String = ""
    ) {
        // SPEC: a mark already on the verse keeps what the reader chose for it. Tapping the verse
        // again, or double tapping the page, must not repaint it brass and drop its label.
        val existing = markOf(context, surah, ayah)
        val keepColor = if (existing != null && color == ReadingMark.COLOR_BRASS) existing.color else color
        val keepLabel = if (existing != null && label.isBlank()) existing.label else label
        val list = marks(context).filterNot { it.surah == surah && it.ayah == ayah }.toMutableList()
        list.add(
            0,
            ReadingMark(
                surah = surah,
                ayah = ayah,
                time = System.currentTimeMillis(),
                page = QuranPages.pageOf(context, surah, ayah),
                color = if (keepColor in ReadingMark.MARK_COLORS) keepColor else ReadingMark.COLOR_BRASS,
                label = ReadingMark.labelKey(keepLabel)
            )
        )
        write(context, KEY_MARKS, list)
    }

    /** Recolours or relabels a mark already on the verse, keeping its place in the list. */
    fun updateMark(context: Context, surah: Int, ayah: Int, color: Int? = null, label: String? = null) {
        val list = marks(context).map {
            if (it.surah != surah || it.ayah != ayah) it
            else it.copy(
                color = color?.takeIf { c -> c in ReadingMark.MARK_COLORS } ?: it.color,
                label = label?.let { l -> ReadingMark.labelKey(l) } ?: it.label
            )
        }
        write(context, KEY_MARKS, list)
    }

    fun markOf(context: Context, surah: Int, ayah: Int): ReadingMark? =
        marks(context).firstOrNull { it.surah == surah && it.ayah == ayah }

    fun removeMark(context: Context, surah: Int, ayah: Int) {
        write(context, KEY_MARKS, marks(context).filterNot { it.surah == surah && it.ayah == ayah })
    }

    fun hasMark(context: Context, surah: Int, ayah: Int): Boolean =
        marks(context).any { it.surah == surah && it.ayah == ayah }

    /** The saved pages, the newest first. */
    fun pageBookmarks(context: Context): List<PageBookmark> {
        Prefs.init(context)
        val raw = Prefs.cache().getString(KEY_PAGES, null) ?: return emptyList()
        return try {
            val array = JSONArray(raw)
            (0 until array.length()).mapNotNull { index ->
                val item = array.optJSONObject(index) ?: return@mapNotNull null
                PageBookmark(
                    page = item.optInt("page", 0),
                    time = item.optLong("time", 0L)
                )
            }.filter { it.page in 1..604 }
        } catch (e: Exception) {
            emptyList()
        }
    }

    fun hasPageBookmark(context: Context, page: Int): Boolean =
        pageBookmarks(context).any { it.page == page }

    fun addPageBookmark(context: Context, page: Int) {
        if (page !in 1..604) return
        val list = pageBookmarks(context).filterNot { it.page == page }.toMutableList()
        list.add(0, PageBookmark(page, System.currentTimeMillis()))
        writePages(context, list.take(MAX_PAGES))
    }

    fun removePageBookmark(context: Context, page: Int) {
        writePages(context, pageBookmarks(context).filterNot { it.page == page })
    }

    /** Saves the page, or takes the save off it; says which it did. */
    fun togglePageBookmark(context: Context, page: Int): Boolean {
        val saved = !hasPageBookmark(context, page)
        if (saved) addPageBookmark(context, page) else removePageBookmark(context, page)
        return saved
    }

    private fun writePages(context: Context, list: List<PageBookmark>) {
        Prefs.init(context)
        val array = JSONArray()
        for (item in list) {
            array.put(JSONObject().apply {
                put("page", item.page)
                put("time", item.time)
            })
        }
        Prefs.cache().edit().putString(KEY_PAGES, array.toString()).apply()
    }

    private fun read(context: Context, key: String): List<ReadingMark> {
        Prefs.init(context)
        val raw = Prefs.cache().getString(key, null) ?: return emptyList()
        return try {
            val array = JSONArray(raw)
            (0 until array.length()).mapNotNull { index ->
                val item = array.optJSONObject(index) ?: return@mapNotNull null
                ReadingMark(
                    surah = item.optInt("surah", 0),
                    ayah = item.optInt("ayah", 0),
                    time = item.optLong("time", 0L),
                    page = item.optInt("page", 0),
                    color = item.optInt("color", ReadingMark.COLOR_BRASS),
                    label = ReadingMark.labelKey(item.optString("label", ""))
                )
            }.filter { it.surah in 1..114 && it.ayah > 0 }
        } catch (e: Exception) {
            emptyList()
        }
    }

    private fun write(context: Context, key: String, list: List<ReadingMark>) {
        Prefs.init(context)
        val array = JSONArray()
        for (item in list) {
            array.put(JSONObject().apply {
                put("surah", item.surah)
                put("ayah", item.ayah)
                put("time", item.time)
                put("page", item.page)
                put("color", item.color)
                put("label", item.label)
            })
        }
        Prefs.cache().edit().putString(key, array.toString()).apply()
    }
}
