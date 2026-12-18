package com.gprayer.app.core

import android.content.Context

/**
 * SPEC: design v19 screen 05 — where a remembrance comes from.
 *
 * The key is the text itself, never a row number: the row order drifts between editions of
 * the book, so a row-keyed table would hand a remembrance the wrong entry after any update.
 * Only rows the data matched exactly carry a number, and the number is the Hisn al-Muslim
 * entry number — the source cites no hadith, so no grading or hadith book is ever printed.
 */
object AdhkarAttribution {

    private const val KEY_LENGTH = 40

    private var cache: Map<String, Int>? = null

    private fun load(context: Context): Map<String, Int> {
        cache?.let { return it }
        val out = HashMap<String, Int>()
        val ambiguous = HashSet<String>()
        try {
            for (line in Assets.text(context, "adhkar_attribution.tsv").lineSequence()) {
                if (line.isBlank() || line.startsWith("v3_row\t")) continue
                val f = line.split('\t')
                if (f.size < 8) continue
                if (!f[4].equals("exact", ignoreCase = true)) continue
                val chapter = f[1].toIntOrNull() ?: continue
                val hisn = f[3].toIntOrNull() ?: continue
                val key = key(chapter, f[7])
                if (key.isEmpty()) continue
                // A prefix can repeat inside one chapter: a key claimed by two different
                // entries is ambiguous, so it is dropped instead of picking one.
                val existing = out[key]
                if (existing != null && existing != hisn) {
                    ambiguous.add(key)
                } else {
                    out[key] = hisn
                }
            }
        } catch (e: Exception) {
            // No table: the screen shows no reference rather than a guessed one.
        }
        for (key in ambiguous) out.remove(key)
        cache = out
        return out
    }

    /** The Hisn al-Muslim entry number for this remembrance, matched on its own words. */
    fun hisnNumber(context: Context, chapterId: Int, text: String): Int? =
        load(context)[key(chapterId, text)]

    fun matchedRows(context: Context): Int = load(context).size

    private fun key(chapterId: Int, text: String): String {
        val normalized = normalize(text).take(KEY_LENGTH)
        return if (normalized.isEmpty()) "" else "$chapterId|$normalized"
    }

    private fun normalize(text: String): String = buildString {
        for (c in text) {
            when {
                c == '﴿' || c == '﴾' || c == '«' || c == '»' || c == '[' || c == ']' -> continue
                c.isWhitespace() -> if (isNotEmpty() && last() != ' ') append(' ')
                else -> append(c)
            }
        }
    }.trim()
}
