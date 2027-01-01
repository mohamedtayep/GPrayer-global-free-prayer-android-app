package com.gprayer.app.core

import android.content.Context
import org.json.JSONObject

/** Settings in and out as a small JSON file the user keeps. */
object Backup {


    // ---- بند ٤: قائمة مسموح بها + قص القيم عند الاستعادة --------------------------
    // الاستعادة كانت بتكتب أي مفتاح وأي رقم جايب من الملف زي ما هو. دلوقتي:
    // ١) المفاتيح الداخلية (هجرة/كاش/توقيع/تحديث) مبتتستوردش ولا بتتصدّر.
    // ٢) أي مفتاح مش موجود أصلًا في التطبيق الحالي بيتجاهل (يعني النسخة الأقدم مش
    //    هتزرع مفاتيح غريبة، والنسخة الأحدث مبتحطّش مفتاح ما بتعرفهوش).
    // ٣) الأرقام بتتقص لمداها المعروف، فملف بايظ مش هيوقف الأذان ولا يخلي «قبل الأذان»
    //    بـ ٩٩٩ دقيقة. النصوص بتتقص لطول معقول.
    private fun isInternal(key: String): Boolean =
        key.startsWith("update_") || key.startsWith("tz_v2_") || key.startsWith("migrat") ||
            key.startsWith("cache") || key.startsWith("last_") || key.startsWith("readiness") ||
            key == "alarm_signature"

    private fun rangeOf(key: String): IntRange? = when {
        key == "pre_alert_minutes" -> 0..60
        key == "alarm_volume_before" -> -1..100
        key.startsWith("offset_") -> -30..30
        key.startsWith("reminder_hour_") -> -1..23
        key.startsWith("reminder_minute_") -> 0..59
        key == "onboarding_step" -> 0..30
        key == "prayed_minutes" -> 5..180
        key == "friday_reminder_hour" -> 0..23
        key == "ward_reminder_hour" -> 0..23
        key == "ward_reminder_minute" -> 0..59
        key == "adhkar_after_minutes" -> 5..60
        key == "khatma_days" -> 1..365
        key == "khatma_pages_done" -> 0..604
        key == "khatma_hour" -> 0..23
        key == "quran_large_size" -> 20..44
        key == "quran_font_size" -> 12..60
        key == "method" -> 0..30
        key == "madhab" -> 0..2
        key == "highlat" -> 0..5
        key == "theme" -> 0..8
        key == "hijri_offset" -> -2..2
        key.startsWith("book_page_") -> 1..10000
        key.startsWith("tasbih_index_") -> 0..1000
        else -> null
    }

    private fun clampInt(key: String, value: Int): Int =
        rangeOf(key)?.let { value.coerceIn(it.first, it.last) } ?: value.coerceIn(-1_000_000, 1_000_000)

    private const val MAX_STRING = 4000

    fun exportJson(context: Context): String {
        Prefs.init(context)
        val all = Prefs.cache().all
        val root = JSONObject()
        root.put("app", "gprayer")
        root.put("format", 1)
        val settings = JSONObject()
        for ((key, value) in all) {
            // بند ١٩: النسخة الاحتياطية كانت بتصدّر أعلام الهجرة وكاشات داخلية، والاستعادة
            // بترجّعها فتعيد تشغيل هجرات خلصت. اللي بيتصدّر هو إعدادات المستخدم بس.
            if (isInternal(key)) continue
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
        val known = Prefs.cache().all
        val editor = Prefs.cache().edit()
        var applied = 0
        for (key in settings.keys()) {
            // بند ٤/١٩: المفاتيح الداخلية مش بتتستورد، وأي مفتاح التطبيق ما بيعرفهوش بيتجاهل،
            // والقيم بتتقص لمداها المعروف بدل ما تتكتب زي ما هي.
            if (isInternal(key)) continue
            if (!known.containsKey(key)) continue
            when (val value = settings.get(key)) {
                is Boolean -> editor.putBoolean(key, value)
                is Int -> editor.putInt(key, clampInt(key, value))
                is Long -> editor.putLong(key, clampInt(key, value.coerceIn(-1_000_000L, 1_000_000L).toInt()).toLong())
                is Double -> editor.putFloat(key, value.toFloat().coerceIn(-1_000_000f, 1_000_000f))
                is String -> editor.putString(key, if (value.length > MAX_STRING) value.substring(0, MAX_STRING) else value)
                else -> continue
            }
            applied += 1
        }
        editor.apply()
        return applied
    }
}
