package com.gprayer.app.core

import org.json.JSONObject
import org.tukaani.xz.XZInputStream
import java.io.File

/**
 * أسماء الأحكام وشرحها بالعربي (١٨٥ حكم) لشاشة «اشرح الحكم».
 * نفس حزمة التجويد: بتتنزّل معاها، والتطبيق بيفتح من غيرها.
 */
object TajweedRules {

    fun load(packed: File): Map<String, String> {
        if (!packed.exists() || packed.length() == 0L) return emptyMap()
        val plain = File(packed.parentFile, packed.nameWithoutExtension + ".json")
        return try {
            if (!plain.exists() || plain.length() == 0L) {
                XZInputStream(packed.inputStream()).use { input ->
                    plain.outputStream().use { output -> input.copyTo(output) }
                }
            }
            val root = JSONObject(plain.readText())
            val rules = root.optJSONArray("rules") ?: return emptyMap()
            val out = HashMap<String, String>(rules.length() * 2)
            for (i in 0 until rules.length()) {
                val rule = rules.optJSONObject(i) ?: continue
                val id = rule.optString("id")
                if (id.isEmpty()) continue
                out[id] = rule.optString("ar")
            }
            out
        } catch (e: Exception) {
            emptyMap()
        }
    }
}
