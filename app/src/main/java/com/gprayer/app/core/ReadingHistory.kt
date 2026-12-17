package com.gprayer.app.core

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject

/** One remembered place in the mushaf. */
data class ReadingMark(val surah: Int, val ayah: Int, val time: Long, val page: Int = 0)

/**
 * Reading positions and manual bookmarks, stored on the device only.
 * The log keeps the latest stops; bookmarks stay until the reader removes them.
 */
object ReadingHistory {

    private const val KEY_LOG = "reading_log"
    private const val KEY_MARKS = "reading_marks"
    private const val MAX_LOG = 60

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

    fun addMark(context: Context, surah: Int, ayah: Int) {
        val list = marks(context).filterNot { it.surah == surah && it.ayah == ayah }.toMutableList()
        list.add(0, ReadingMark(surah, ayah, System.currentTimeMillis(), QuranPages.pageOf(context, surah, ayah)))
        write(context, KEY_MARKS, list)
    }

    fun removeMark(context: Context, surah: Int, ayah: Int) {
        write(context, KEY_MARKS, marks(context).filterNot { it.surah == surah && it.ayah == ayah })
    }

    fun hasMark(context: Context, surah: Int, ayah: Int): Boolean =
        marks(context).any { it.surah == surah && it.ayah == ayah }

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
                    page = item.optInt("page", 0)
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
            })
        }
        Prefs.cache().edit().putString(key, array.toString()).apply()
    }
}
