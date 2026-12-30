package com.gprayer.app.core

import android.content.Context

data class DhikrItem(val repeat: Int, val text: String, val row: Int = 0)
data class DhikrChapter(val id: Int, val title: String, val items: List<DhikrItem>)

/** Hisn al-Muslim, from hisnmuslim.com (the book's own publisher), bundled offline. */
object AdhkarRepository {

    private var cache: List<DhikrChapter>? = null

    fun chapters(context: Context): List<DhikrChapter> {
        cache?.let { return it }
        val out = ArrayList<DhikrChapter>()
        var id = 0
        var title = ""
        var items = ArrayList<DhikrItem>()
        // The attribution table keys on the row number in this file, so the parser carries it.
        var row = 0
        fun flush() {
            if (id != 0 && items.isNotEmpty()) out.add(DhikrChapter(id, title, items))
        }
        for (line in Assets.unxz(context, "adhkar.xz").lineSequence()) {
            if (line.startsWith("#C\t")) {
                flush()
                val f = line.split('\t')
                id = f.getOrNull(1)?.toIntOrNull() ?: 0
                title = f.getOrNull(2).orEmpty()
                items = ArrayList()
                continue
            }
            if (line.isEmpty() || id == 0) continue
            val tab = line.indexOf('\t')
            if (tab <= 0) continue
            row++
            items.add(DhikrItem(line.substring(0, tab).toIntOrNull() ?: 1, line.substring(tab + 1), row))
        }
        flush()
        cache = out
        return out
    }

    fun chapter(context: Context, id: Int): DhikrChapter? =
        chapters(context).firstOrNull { it.id == id }

    /** Chapter 27 of Hisn al-Muslim: morning and evening remembrances. */
    const val MORNING_EVENING = 27
}
