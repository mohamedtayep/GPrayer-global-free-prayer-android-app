package com.gprayer.app.core

import android.content.Context

/**
 * SPEC: the remembrance counter belongs to the dhikr itself, not to the screen — closing the
 * chapter or turning the phone must not wipe it. Keyed by the chapter and the dhikr's own
 * text, so a row that moves in a later edition keeps its count instead of taking another's.
 */
object AdhkarCounts {

    private const val FILE = "adhkar_counts"

    private fun prefs(context: Context) =
        context.applicationContext.getSharedPreferences(FILE, Context.MODE_PRIVATE)

    private fun key(chapter: Int, text: String) = "$chapter:${text.hashCode()}"

    fun get(context: Context, chapter: Int, text: String): Int =
        prefs(context).getInt(key(chapter, text), 0)

    fun set(context: Context, chapter: Int, text: String, done: Int) {
        if (done <= 0) prefs(context).edit().remove(key(chapter, text)).apply()
        else prefs(context).edit().putInt(key(chapter, text), done).apply()
    }

    fun clearChapter(context: Context, chapter: Int) {
        val prefix = "$chapter:"
        val edit = prefs(context).edit()
        for (name in prefs(context).all.keys) if (name.startsWith(prefix)) edit.remove(name)
        edit.apply()
    }
}
