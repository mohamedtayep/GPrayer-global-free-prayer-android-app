package com.gprayer.app.core

import android.content.Context
import org.json.JSONObject

/** Settings in and out as a small JSON file the user keeps. */
object Backup {

    fun exportJson(context: Context): String {
        Prefs.init(context)
        val all = Prefs.cache().all
        val root = JSONObject()
        root.put("app", "gprayer")
        root.put("format", 1)
        val settings = JSONObject()
        for ((key, value) in all) {
            if (key.startsWith("update_")) continue
            settings.put(key, value)
        }
        root.put("settings", settings)
        // SPEC: the notes live in a file of their own, so they are carried by name, not by luck.
        val notes = org.json.JSONArray()
        for (entry in AyahNotes.all(context)) {
            notes.put(JSONObject().apply {
                put("surah", entry.surah)
                put("ayah", entry.ayah)
                put("text", entry.text)
            })
        }
        root.put("notes", notes)
        return root.toString(2)
    }

    /** Returns how many settings were applied, or -1 when the file is not ours. */
    fun importJson(context: Context, body: String): Int {
        Prefs.init(context)
        val root = try {
            JSONObject(body)
        } catch (e: Exception) {
            return -1
        }
        if (root.optString("app") != "gprayer") return -1
        root.optJSONArray("notes")?.let { array ->
            for (i in 0 until array.length()) {
                val note = array.optJSONObject(i) ?: continue
                val surah = note.optInt("surah")
                val ayah = note.optInt("ayah")
                val text = note.optString("text")
                if (surah > 0 && ayah > 0 && text.isNotBlank()) AyahNotes.set(context, surah, ayah, text)
            }
        }
        val settings = root.optJSONObject("settings") ?: return -1
        val editor = Prefs.cache().edit()
        var applied = 0
        for (key in settings.keys()) {
            if (key.startsWith("update_")) continue
            when (val value = settings.get(key)) {
                is Boolean -> editor.putBoolean(key, value)
                is Int -> editor.putInt(key, value)
                is Long -> editor.putLong(key, value)
                is Double -> editor.putFloat(key, value.toFloat())
                is String -> editor.putString(key, value)
                else -> continue
            }
            applied += 1
        }
        editor.apply()
        return applied
    }
}
