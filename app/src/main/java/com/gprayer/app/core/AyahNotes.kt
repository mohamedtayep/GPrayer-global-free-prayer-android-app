package com.gprayer.app.core

import android.content.Context

/**
 * SPEC: a note belongs to one verse, on this device only — no account, no cloud, no sync.
 * The key is the verse itself, so a note never drifts to another ayah.
 */
object AyahNotes {

    private const val FILE = "ayah_notes"

    private fun prefs(context: Context) =
        context.applicationContext.getSharedPreferences(FILE, Context.MODE_PRIVATE)

    private fun key(surah: Int, ayah: Int) = "$surah:$ayah"

    fun get(context: Context, surah: Int, ayah: Int): String? =
        prefs(context).getString(key(surah, ayah), null)?.takeIf { it.isNotBlank() }

    fun has(context: Context, surah: Int, ayah: Int): Boolean = get(context, surah, ayah) != null

    fun set(context: Context, surah: Int, ayah: Int, text: String) {
        val clean = text.trim()
        if (clean.isEmpty()) {
            delete(context, surah, ayah)
        } else {
            prefs(context).edit().putString(key(surah, ayah), clean).apply()
        }
    }

    fun delete(context: Context, surah: Int, ayah: Int) {
        prefs(context).edit().remove(key(surah, ayah)).apply()
    }

    fun count(context: Context): Int = prefs(context).all.size
}
