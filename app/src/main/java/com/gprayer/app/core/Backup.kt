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
            // بند ١٩: النسخة الاحتياطية كانت بتصدّر أعلام الهجرة وكاشات داخلية، والاستعادة
            // بترجّعها فتعيد تشغيل هجرات خلصت. اللي بيتصدّر هو إعدادات المستخدم بس.
            if (key.startsWith("tz_v2_") || key.startsWith("migrat") || key.startsWith("cache") ||
                key.startsWith("last_") || key.startsWith("readiness") || key == "alarm_signature"
            ) continue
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
        // قرار محمد (٣٠ ديسمبر): ملف واحد فيه الإعدادات + العلامات + الختمة + الورد +
        // عدّادات الأذكار. الإعدادات والعلامات والختمة والورد كلهم في Prefs (فبقوا في
        // "settings" فعلًا)؛ عدّادات الأذكار هي المخزن الوحيد في ملف تاني، فبتتضاف هنا.
        val adhkar = JSONObject()
        for ((name, value) in AdhkarCounts.dump(context)) adhkar.put(name, value)
        root.put("adhkar", adhkar)
        // النسخة الموسّعة: تقدّم السماع (اللي اتسمع من كل سورة وآخر موضع وقف عنده
        // المستخدم) كان في ملف تفضيلات منفصل وبيضيع عند الاستعادة.
        root.put("listening", ListeningProgress.dump(context))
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
        root.optJSONObject("adhkar")?.let { AdhkarCounts.restore(context, it) }
        root.optJSONObject("listening")?.let { ListeningProgress.restore(context, it) }
        val settings = root.optJSONObject("settings") ?: return -1
        val editor = Prefs.cache().edit()
        var applied = 0
        for (key in settings.keys()) {
            if (key.startsWith("update_")) continue
            // بند ١٩: قيم غير متحقَّقة. المفاتيح الداخلية (هجرة/كاش/توقيع) مش بتتستورد،
            // والقيم الرقمية بتتقص لمداها المعروف بدل ما تتكتب زي ما هي.
            if (key.startsWith("tz_v2_") || key.startsWith("migrat") || key.startsWith("cache") ||
                key.startsWith("last_") || key.startsWith("readiness") || key == "alarm_signature"
            ) continue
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
