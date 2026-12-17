package com.gprayer.app.core

import android.content.Context

/** Pickthall's English translation (public domain), bundled offline. */
object TranslationRepository {

    private var cache: Array<Array<String>>? = null

    private fun load(context: Context): Array<Array<String>> {
        cache?.let { return it }
        val data = Array(QuranMeta.SURAH_COUNT) { arrayOfNulls<String>(QuranMeta.ayahCounts[it]) }
        for (line in Assets.unxz(context, "translation_en.xz").lineSequence()) {
            if (line.isEmpty()) continue
            val first = line.indexOf('\t')
            if (first <= 0) continue
            val second = line.indexOf('\t', first + 1)
            if (second <= 0) continue
            val sura = line.substring(0, first).toIntOrNull() ?: continue
            val aya = line.substring(first + 1, second).toIntOrNull() ?: continue
            if (sura !in 1..QuranMeta.SURAH_COUNT) continue
            val row = data[sura - 1]
            if (aya !in 1..row.size) continue
            row[aya - 1] = line.substring(second + 1)
        }
        val filled = Array(QuranMeta.SURAH_COUNT) { index ->
            Array(QuranMeta.ayahCounts[index]) { aya -> data[index][aya] ?: "" }
        }
        cache = filled
        return filled
    }

    fun ayah(context: Context, surah: Int, ayah: Int): String = try {
        load(context).getOrNull(surah - 1)?.getOrNull(ayah - 1).orEmpty()
    } catch (e: Exception) {
        ""
    }

    const val CREDIT = "M. Pickthall (1930), public domain"
}
