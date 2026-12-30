package com.gprayer.app.core

import android.content.Context
import android.content.SharedPreferences

/**
 * SPEC: listening — what has been heard, and where the listener stopped.
 *
 * Two things live here and nothing else does:
 *  - the verses already heard, per reciter and surah, so a page can show them as done;
 *  - the last verse the listener was on, so the listen tab can offer to carry on from it.
 *
 * Kept in its own preferences file, so progress survives a restart and is never mixed with
 * the app's settings. A verse counts as heard only when its own slice played to the end:
 * stopping half way through a verse leaves it unmarked.
 */
object ListeningProgress {

    private const val FILE = "gprayer_listening"

    private const val K_DONE = "done"
    private const val K_STOP_CODE = "stop_code"
    private const val K_STOP_SURAH = "stop_surah"
    private const val K_STOP_AYAH = "stop_ayah"
    private const val K_STOP_AT = "stop_at"
    private const val K_MODE = "mode"

    private val lock = Any()

    /** How much of the surah the listen bar is set to play. */
    enum class Mode {
        /** One verse, then it stops. */
        SINGLE,

        /** From the verse on screen to the last verse of the surah. */
        TO_END,

        /** The passage picked by hand. */
        RANGE;

        companion object {
            fun of(name: String?): Mode = values().firstOrNull { it.name == name } ?: SINGLE
        }
    }

    /** Where the listener stopped: which reciter, which verse, and when. */
    data class Stop(val code: String, val surah: Int, val ayah: Int, val at: Long)

    private fun prefs(context: Context): SharedPreferences =
        context.applicationContext.getSharedPreferences(FILE, Context.MODE_PRIVATE)

    /** النسخة الاحتياطية الموسّعة: تقدّم السماع كله ككائن JSON (مفاتيح وقيم). */
    fun dump(context: Context): org.json.JSONObject {
        val out = org.json.JSONObject()
        for ((key, value) in prefs(context).all) {
            when (value) {
                is String -> out.put(key, value)
                is Int -> out.put(key, value)
                is Long -> out.put(key, value)
                is Boolean -> out.put(key, value)
                is Float -> out.put(key, value.toDouble())
                else -> continue
            }
        }
        return out
    }

    fun restore(context: Context, body: org.json.JSONObject) {
        val editor = prefs(context).edit()
        for (key in body.keys()) {
            when (val value = body.get(key)) {
                is Boolean -> editor.putBoolean(key, value)
                is Int -> editor.putInt(key, value)
                is Long -> editor.putLong(key, value)
                is Double -> editor.putFloat(key, value.toFloat())
                is String -> editor.putString(key, value)
                else -> continue
            }
        }
        editor.apply()
    }

    private fun key(code: String, surah: Int): String = "$K_DONE.$code.$surah"

    private fun totalOf(surah: Int): Int =
        if (surah in 1..QuranMeta.SURAH_COUNT) QuranMeta.ayahCounts[surah - 1] else 0

    // ---- what has been heard ------------------------------------------------

    /**
     * One flag per verse of the surah, in verse order. The page asks for this once and then
     * reads the array, so a page of fifteen verses is one read, not fifteen.
     */
    fun listened(context: Context, code: String, surah: Int): BooleanArray {
        val total = totalOf(surah)
        val out = BooleanArray(total)
        if (total == 0 || code.isEmpty()) return out
        val raw = prefs(context).getString(key(code, surah), null) ?: return out
        for (range in parse(raw)) {
            for (ayah in range) {
                if (ayah in 1..total) out[ayah - 1] = true
            }
        }
        return out
    }

    fun isListened(context: Context, code: String, surah: Int, ayah: Int): Boolean {
        val total = totalOf(surah)
        if (ayah !in 1..total) return false
        return listened(context, code, surah)[ayah - 1]
    }

    fun count(context: Context, code: String, surah: Int): Int =
        listened(context, code, surah).count { it }

    /** Marks one verse as heard. Returns true only when it was not marked before. */
    fun mark(context: Context, code: String, surah: Int, ayah: Int): Boolean {
        val total = totalOf(surah)
        if (code.isEmpty() || ayah !in 1..total) return false
        synchronized(lock) {
            val flags = listened(context, code, surah)
            if (flags[ayah - 1]) return false
            flags[ayah - 1] = true
            write(context, code, surah, flags)
            return true
        }
    }

    /** Marks every verse of a passage as heard, for a passage played straight through. */
    fun markRange(context: Context, code: String, surah: Int, fromAyah: Int, toAyah: Int): Int {
        val total = totalOf(surah)
        if (code.isEmpty() || total == 0) return 0
        val from = fromAyah.coerceIn(1, total)
        val to = toAyah.coerceIn(from, total)
        synchronized(lock) {
            val flags = listened(context, code, surah)
            var added = 0
            for (ayah in from..to) {
                if (!flags[ayah - 1]) {
                    flags[ayah - 1] = true
                    added++
                }
            }
            if (added > 0) write(context, code, surah, flags)
            return added
        }
    }

    /** Forgets the surah for one reciter, so it can be listened again from a clean sheet. */
    fun clear(context: Context, code: String, surah: Int) {
        synchronized(lock) {
            prefs(context).edit().remove(key(code, surah)).apply()
        }
    }

    fun clearAll(context: Context) {
        synchronized(lock) {
            prefs(context).edit().clear().apply()
        }
    }

    // ---- where the listener stopped ----------------------------------------

    fun setStop(context: Context, code: String, surah: Int, ayah: Int) {
        if (code.isEmpty()) return
        val total = totalOf(surah)
        if (ayah !in 1..total) return
        prefs(context).edit()
            .putString(K_STOP_CODE, code)
            .putInt(K_STOP_SURAH, surah)
            .putInt(K_STOP_AYAH, ayah)
            .putLong(K_STOP_AT, System.currentTimeMillis())
            .apply()
    }

    fun stop(context: Context): Stop? {
        val p = prefs(context)
        val code = p.getString(K_STOP_CODE, null) ?: return null
        val surah = p.getInt(K_STOP_SURAH, 0)
        val ayah = p.getInt(K_STOP_AYAH, 0)
        if (code.isEmpty() || surah !in 1..QuranMeta.SURAH_COUNT) return null
        if (ayah !in 1..totalOf(surah)) return null
        return Stop(code, surah, ayah, p.getLong(K_STOP_AT, 0L))
    }

    fun clearStop(context: Context) {
        prefs(context).edit()
            .remove(K_STOP_CODE)
            .remove(K_STOP_SURAH)
            .remove(K_STOP_AYAH)
            .remove(K_STOP_AT)
            .apply()
    }

    // ---- the passage the bar is set to -------------------------------------

    fun mode(context: Context): Mode = Mode.of(prefs(context).getString(K_MODE, null))

    fun setMode(context: Context, mode: Mode) {
        prefs(context).edit().putString(K_MODE, mode.name).apply()
    }

    // ---- storage ------------------------------------------------------------

    /** "1-7,9,12-15" - compact, and readable in a preferences dump. */
    private fun parse(raw: String): List<IntRange> {
        if (raw.isBlank()) return emptyList()
        val out = ArrayList<IntRange>()
        for (part in raw.split(',')) {
            val piece = part.trim()
            if (piece.isEmpty()) continue
            val dash = piece.indexOf('-')
            if (dash <= 0) {
                val single = piece.toIntOrNull() ?: continue
                out.add(single..single)
            } else {
                val first = piece.substring(0, dash).toIntOrNull() ?: continue
                val last = piece.substring(dash + 1).toIntOrNull() ?: continue
                if (last >= first) out.add(first..last)
            }
        }
        return out
    }

    private fun format(flags: BooleanArray): String {
        val parts = ArrayList<String>()
        var ayah = 0
        while (ayah < flags.size) {
            if (!flags[ayah]) {
                ayah++
                continue
            }
            val start = ayah
            while (ayah + 1 < flags.size && flags[ayah + 1]) ayah++
            val end = ayah
            parts.add(if (start == end) "${start + 1}" else "${start + 1}-${end + 1}")
            ayah++
        }
        return parts.joinToString(",")
    }

    private fun write(context: Context, code: String, surah: Int, flags: BooleanArray) {
        val text = format(flags)
        val edit = prefs(context).edit()
        if (text.isEmpty()) edit.remove(key(code, surah)) else edit.putString(key(code, surah), text)
        edit.apply()
    }
}
