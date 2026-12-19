package com.gprayer.app.core

import org.json.JSONObject
import org.tukaani.xz.XZInputStream
import java.io.File

/**
 * أسماء الأحكام وشرحها بالعربي (١٨٥ حكم) لشاشة «اشرح الحكم».
 * نفس حزمة التجويد: بتتنزّل معاها، والتطبيق بيفتح من غيرها.
 */
object TajweedRules {

    @Volatile
    private var cached: Map<String, String>? = null

    /**
     * The shipped pack, read once: rule id -> «اسم الحكم وشرحه». The annotations ship inside the
     * app next to the colour pack, so nothing is downloaded and nothing leaves the device; a
     * missing or damaged pack answers empty and the reader simply sees no rule line.
     */
    fun forContext(context: android.content.Context): Map<String, String> {
        cached?.let { return it }
        val map = try {
            // The pack ships beside the colour pack; both spellings are accepted so a rename on
            // the data side cannot silently take the rule line away.
            var loaded: Map<String, String> = emptyMap()
            for (name in listOf("tajweed_rules.json.xz", "tajweed_rules.xz")) {
                val target = File(context.cacheDir, name)
                if (!target.exists() || target.length() == 0L) {
                    try {
                        context.assets.open("content/$name").use { input ->
                            target.outputStream().use { output -> input.copyTo(output) }
                        }
                    } catch (e: Exception) {
                        continue
                    }
                }
                loaded = load(target)
                if (loaded.isNotEmpty()) break
            }
            loaded
        } catch (e: Exception) {
            emptyMap()
        }
        cached = map
        return map
    }

    /** What one rule is: its name and its explanation, or null when the pack has no such rule. */
    fun explain(context: android.content.Context, ruleId: String): String? =
        forContext(context)[ruleId]?.takeIf { it.isNotBlank() }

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
