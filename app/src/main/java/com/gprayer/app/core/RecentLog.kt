package com.gprayer.app.core

import android.content.Context

/** The last places the user opened, shown on the index screen as "سجل التوقف". */
object RecentLog {

    /** SPEC: day 1 — the alarm path writes its state here so the readiness screen can show it. */
    const val KIND_ALARM = 9

    /** قياس التلاوة: موضع المشغّل الحقيقي مقابل ساعة الجهاز (قرار محمد ٣٠ ديسمبر). */
    const val KIND_AUDIO = 10

    private const val KEY = "recent_entries"
    private const val MAX = 24
    private const val SEP = "\n"

    data class Entry(val kind: Int, val a: String, val b: Int, val title: String, val subtitle: String)

    fun all(context: Context): List<Entry> {
        Prefs.init(context)
        val raw = Prefs.cache().getString(KEY, "").orEmpty()
        if (raw.isEmpty()) return emptyList()
        return raw.split(SEP).mapNotNull { line ->
            val f = line.split('|')
            if (f.size < 5) null
            else Entry(f[0].toIntOrNull() ?: 0, f[1], f[2].toIntOrNull() ?: 0, f[3], f[4])
        }
    }

    fun push(context: Context, entry: Entry) {
        Prefs.init(context)
        val list = all(context).filterNot { it.kind == entry.kind && it.a == entry.a && it.b == entry.b }
        val next = (listOf(entry) + list).take(MAX)
        val raw = next.joinToString(SEP) { "${it.kind}|${it.a}|${it.b}|${it.title}|${it.subtitle}" }
        Prefs.cache().edit().putString(KEY, raw).apply()
    }

    fun clear(context: Context) {
        Prefs.init(context)
        Prefs.cache().edit().remove(KEY).apply()
    }
}
