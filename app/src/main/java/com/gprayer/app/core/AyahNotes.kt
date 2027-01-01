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

    /** One saved note, in mushaf order. */
    data class Entry(val surah: Int, val ayah: Int, val text: String)

    /**
     * Every note on the device, ordered by surah then ayah. Keys are "surah:ayah", so a note
     * whose key no longer parses is skipped rather than shown against the wrong verse.
     */
    fun all(context: Context): List<Entry> = prefs(context).all.mapNotNull { (key, value) ->
        val parts = key.split(":")
        if (parts.size != 2) return@mapNotNull null
        val surah = parts[0].toIntOrNull() ?: return@mapNotNull null
        val ayah = parts[1].toIntOrNull() ?: return@mapNotNull null
        if (surah !in 1..QuranMeta.SURAH_COUNT) return@mapNotNull null
        if (ayah !in 1..QuranMeta.ayahCounts[surah - 1]) return@mapNotNull null
        val text = (value as? String)?.trim().orEmpty()
        if (text.isEmpty()) null else Entry(surah, ayah, text)
    }.sortedWith(compareBy({ it.surah }, { it.ayah }))

    /**
     * محرّر الملاحظة — مكوّن واحد للقارئين (توحيد البالونة): كان جوه القارئ النصي بس،
     * فأيقونة «ملاحظة» في وضع الصور كانت ظاهرة ومش بتعمل حاجة.
     */
    fun editDialog(
        activity: android.app.Activity,
        surah: Int,
        ayah: Int,
        onChanged: () -> Unit = {}
    ) {
        val field = android.widget.EditText(activity).apply {
            setText(get(activity, surah, ayah).orEmpty())
            hint = activity.getString(com.gprayer.app.R.string.ayah_note_hint)
            setPadding(24, 24, 24, 24)
            minLines = 3
            gravity = android.view.Gravity.TOP or android.view.Gravity.START
        }
        val dialog = androidx.appcompat.app.AlertDialog.Builder(activity)
            .setTitle(
                activity.getString(
                    com.gprayer.app.R.string.ayah_note_title,
                    Digits.of(surah.toString()),
                    Digits.of(ayah.toString())
                )
            )
            .setView(field)
            .setPositiveButton(com.gprayer.app.R.string.save, null)
            .setNeutralButton(com.gprayer.app.R.string.ayah_note_delete, null)
            .setNegativeButton(com.gprayer.app.R.string.close, null)
            .create()
        dialog.setOnShowListener {
            dialog.getButton(androidx.appcompat.app.AlertDialog.BUTTON_POSITIVE).setOnClickListener {
                set(activity, surah, ayah, field.text.toString())
                dialog.dismiss()
                onChanged()
            }
            dialog.getButton(androidx.appcompat.app.AlertDialog.BUTTON_NEUTRAL).setOnClickListener {
                delete(activity, surah, ayah)
                dialog.dismiss()
                onChanged()
            }
        }
        dialog.show()
    }
}
