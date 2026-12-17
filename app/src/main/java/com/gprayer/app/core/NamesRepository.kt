package com.gprayer.app.core

import android.content.Context

/** The names enumerated in Jami' at-Tirmidhi 3507, bundled verbatim. */
object NamesRepository {

    private var cache: List<String>? = null

    fun names(context: Context): List<String> {
        cache?.let { return it }
        val out = ArrayList<String>()
        for (line in Assets.unxz(context, "names.xz").lineSequence()) {
            val tab = line.indexOf('\t')
            if (tab <= 0) continue
            val name = line.substring(tab + 1).trim()
            if (name.isNotEmpty()) out.add(name)
        }
        cache = out
        return out
    }

    const val REFERENCE = "جامع الترمذي ٣٥٠٧"
    const val REFERENCE_EN = "Jami' at-Tirmidhi 3507"
}
