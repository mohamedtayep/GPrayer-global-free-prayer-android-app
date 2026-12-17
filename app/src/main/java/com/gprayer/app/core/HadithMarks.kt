package com.gprayer.app.core

import android.content.Context

/** Bookmarked hadith: collection key, hadith number and the chapter it came from. */
data class HadithMark(val collection: String, val number: Int, val chapter: Int, val preview: String)

object HadithMarks {

    private const val KEY = "hadith_marks"
    private const val SEP = "\n"

    fun all(context: Context): List<HadithMark> {
        Prefs.init(context)
        val raw = Prefs.cache().getString(KEY, "").orEmpty()
        if (raw.isBlank()) return emptyList()
        return raw.split(SEP).mapNotNull { line ->
            val f = line.split('|')
            if (f.size < 4) null
            else HadithMark(f[0], f[1].toIntOrNull() ?: return@mapNotNull null, f[2].toIntOrNull() ?: 0, f[3])
        }
    }

    fun has(context: Context, collection: String, number: Int): Boolean =
        all(context).any { it.collection == collection && it.number == number }

    fun toggle(context: Context, mark: HadithMark): Boolean {
        val list = all(context).toMutableList()
        val existing = list.indexOfFirst { it.collection == mark.collection && it.number == mark.number }
        val added = existing < 0
        if (added) list.add(0, mark) else list.removeAt(existing)
        val raw = list.joinToString(SEP) {
            "${it.collection}|${it.number}|${it.chapter}|${it.preview.replace('|', ' ').replace('\n', ' ')}"
        }
        Prefs.init(context)
        Prefs.cache().edit().putString(KEY, raw).apply()
        return added
    }
}
