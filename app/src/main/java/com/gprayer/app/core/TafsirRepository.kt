package com.gprayer.app.core

import android.content.Context

/**
 * التفسير الميسر — bundled offline (399 KB compressed, 5,278 ayat).
 * Source: King Fahd Complex edition distributed through quran.com's open API,
 * fetched at build time. No network at runtime.
 */
object TafsirRepository {

    private var map: HashMap<String, String>? = null

    private fun load(context: Context): HashMap<String, String> {
        map?.let { return it }
        val out = HashMap<String, String>(6300)
        for (line in Assets.unxz(context, "tafsir.xz").lineSequence()) {
            if (line.isEmpty()) continue
            val tab = line.indexOf('\t')
            if (tab <= 0) continue
            out[line.substring(0, tab)] = line.substring(tab + 1)
        }
        map = out
        return out
    }

    fun of(context: Context, surah: Int, ayah: Int): String =
        load(context)["$surah:$ayah"].orEmpty()
}
