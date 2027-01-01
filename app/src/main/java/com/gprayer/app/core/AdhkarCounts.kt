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


    /** كل العدّادات المحفوظة، للنسخة الاحتياطية: المفتاح زي ما هو والقيمة العدّاد. */
    fun dump(context: Context): Map<String, Int> {
        val out = HashMap<String, Int>()
        for ((name, value) in prefs(context).all) {
            if (value is Int) out[name] = value
        }
        return out
    }

    /** رجوع العدّادات من ملف النسخة الاحتياطية — بتستبدل اللي موجود بنفس المفتاح. */
    fun restore(context: Context, values: org.json.JSONObject) {
        val edit = prefs(context).edit()
        for (name in values.keys()) {
            val count = values.optInt(name, 0)
            if (count > 0) edit.putInt(name, count) else edit.remove(name)
        }
        edit.apply()
    }

    fun clearChapter(context: Context, chapter: Int) {
        val prefix = "$chapter:"
        val edit = prefs(context).edit()
        for (name in prefs(context).all.keys) if (name.startsWith(prefix)) edit.remove(name)
        edit.apply()
    }
}
