package com.gprayer.app.core

import android.content.Context

/**
 * SPEC: design v19 screen 05 — where a remembrance comes from.
 *
 * The table maps each row of the build's own adhkar file to its Hisn al-Muslim entry number,
 * and only where the two texts matched exactly. Order is not a key: the row numbers drift
 * between editions. The number is the book's entry number — the source dataset cites no
 * hadith — so nothing else is ever printed, and an unclear row gets no chip at all.
 */
object AdhkarAttribution {

    private var cache: Map<Int, Int>? = null

    private fun load(context: Context): Map<Int, Int> {
        cache?.let { return it }
        val out = HashMap<Int, Int>()
        try {
            for (line in Assets.text(context, "adhkar_attribution.tsv").lineSequence()) {
                if (line.isBlank() || line.startsWith("v3_row\t")) continue
                val f = line.split('\t')
                if (f.size < 6) continue
                if (!f[4].equals("exact", ignoreCase = true)) continue
                val buildRow = f[5].toIntOrNull() ?: continue
                val hisn = f[3].toIntOrNull() ?: continue
                out[buildRow] = hisn
            }
        } catch (e: Exception) {
            // No table: the screen shows no reference rather than a guessed one.
        }
        cache = out
        return out
    }

    /** The Hisn al-Muslim entry number for a row of the build's own file, when it matched. */
    fun hisnNumber(context: Context, row: Int): Int? = load(context)[row]

    fun matchedRows(context: Context): Int = load(context).size
}
