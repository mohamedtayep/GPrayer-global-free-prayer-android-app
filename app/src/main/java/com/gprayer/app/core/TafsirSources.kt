package com.gprayer.app.core

import android.content.Context

/**
 * SPEC: the reader chooses which commentary it shows. Only the Muyassar is bundled today; the
 * picker exists so a second one can be added without rebuilding the sheet, and it never offers
 * a commentary that is not on the device — a greyed entry that says so is honest, a silent
 * fallback is not.
 */
data class TafsirSource(val key: String, val name: String, val available: Boolean)

object TafsirSources {

    const val MUYASSAR = "muyassar"

    fun all(): List<TafsirSource> = listOf(
        TafsirSource(MUYASSAR, "التفسير الميسر", true)
    )

    fun available(): List<TafsirSource> = all().filter { it.available }

    fun current(context: Context): TafsirSource {
        Prefs.init(context)
        val key = Prefs.tafsirSource
        return available().firstOrNull { it.key == key } ?: available().first()
    }

    fun select(context: Context, key: String) {
        Prefs.init(context)
        if (available().any { it.key == key }) Prefs.tafsirSource = key
    }
}
