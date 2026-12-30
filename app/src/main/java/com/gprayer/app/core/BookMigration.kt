package com.gprayer.app.core

import android.content.Context

/**
 * SPEC: a book's pages can be re-ordered under a reader who already has a place in it.
 *
 * Riyad al-Salihin shipped with its pages out of reading order; the corrected order is a
 * different page for the same hadith. The reader's own mark must follow the text, not the page
 * number: the shipped map turns the old page into the page that now carries the same words.
 * A page the map cannot place is left exactly where it was - a wrong jump is worse than none.
 */
object BookMigration {

    private const val KEY_RIYAD = "riyad"
    private const val DONE = "riyad_pages_reordered_v1"

    /** Runs once per install; afterwards the stored page is already in the new order. */
    fun apply(context: Context) {
        if (Prefs.isMigrationDone(DONE)) return
        val map = readMap(context) ?: return
        val old = Prefs.bookPage(KEY_RIYAD)
        val moved = map.getOrNull(old - 1) ?: 0
        if (moved > 0) Prefs.setBookPage(KEY_RIYAD, moved)
        Prefs.markMigrationDone(DONE)
    }

    private fun readMap(context: Context): List<Int>? {
        return try {
            val text = context.assets.open("content/riyad_page_map.json").use {
                String(it.readBytes(), Charsets.UTF_8)
            }
            val array = org.json.JSONObject(text).optJSONArray("map")
            if (array == null) {
                null
            } else {
                val out = ArrayList<Int>(array.length())
                for (i in 0 until array.length()) out.add(array.optInt(i, 0))
                out
            }
        } catch (e: Exception) {
            null
        }
    }
}
