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


    /** مفاتيح الأسماء بنفس ترتيب [names] — عشان المعنى يتربط بالاسم مش بترتيبه. */
    private var keysCache: List<String>? = null

    fun keys(context: Context): List<String> {
        keysCache?.let { return it }
        val out = ArrayList<String>()
        for (line in Assets.unxz(context, "names.xz").lineSequence()) {
            val tab = line.indexOf('\t')
            if (tab <= 0) continue
            out.add(line.substring(0, tab).trim())
        }
        keysCache = out
        return out
    }

    /** معنى اسم ودليله — عربي بس، من ملف البيانات `names_meanings.xz`. */
    data class Meaning(val meaning: String, val evidence: String)

    private var meaningsCache: Map<String, Meaning>? = null

    /**
     * ملف المعاني: سطر لكل اسم، أربع خانات بتاب:
     * `المفتاح \t الاسم \t المعنى \t الدليل` — والدليل ممكن يبقى فاضي.
     * لو الملف لسه مش موجود (وكيل البيانات بيجهّزه) الشاشة بتفضل شغالة بالاسم بس.
     */
    fun meanings(context: Context): Map<String, Meaning> {
        meaningsCache?.let { return it }
        val out = HashMap<String, Meaning>()
        val raw = runCatching { Assets.unxz(context, "names_meanings.xz") }.getOrNull()
        if (raw != null) {
            for (line in raw.lineSequence()) {
                val cells = line.split('\t')
                if (cells.size < 3) continue
                val key = cells[0].trim()
                val meaning = cells[2].trim()
                if (key.isEmpty() || meaning.isEmpty()) continue
                out[key] = Meaning(meaning, cells.getOrNull(3)?.trim().orEmpty())
            }
        }
        meaningsCache = out
        return out
    }

    const val REFERENCE = "جامع الترمذي ٣٥٠٧"
    const val REFERENCE_EN = "Jami' at-Tirmidhi 3507"
}
