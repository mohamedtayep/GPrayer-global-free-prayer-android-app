package com.gprayer.app.core

import android.content.Context
import java.util.zip.GZIPInputStream

/**
 * SPEC (134): الإعراب والبلاغة لكل آية.
 *
 * المصدران من «الموسوعة القرآنية quranpedia.net» (نسخة 2026-08-10):
 * - الإعراب: «إعراب القرآن» للدعاس — ٦٢٣٢ آية.
 * - البلاغة: «إرشاد العقل السليم» لأبي السعود — ٦٢٠٥ آية.
 * الرخصة: الاستخدام داخل التطبيقات مجاني بلا اشتراط ذكر، والذكر محل تقدير — ونحن نذكره.
 *
 * الملفات في assets/quranpedia/<kind>/<surah>.json.gz ومفتاحها رقم الآية،
 * وبتُقرأ مرة واحدة لكل سورة وتُحفظ في الذاكرة.
 */
object QuranSources {

    const val IRAB = "irab"
    const val BALAGHA = "balagha"

    /** المصدر المختار للإعراب: الدعاس (قرار محمد). التبديل بسطر واحد لو احتاج. */
    @Volatile var irabSource: String = IRAB

    private val cache = HashMap<String, Map<Int, String>>()

    fun text(context: Context, kind: String, surah: Int, ayah: Int): String? {
        val dir = if (kind == IRAB) irabSource else kind
        val key = "$dir:$surah"
        val table = cache[key] ?: load(context, dir, surah)?.also { cache[key] = it } ?: return null
        return table[ayah]
    }

    fun has(context: Context, kind: String, surah: Int, ayah: Int): Boolean =
        text(context, kind, surah, ayah) != null

    private fun load(context: Context, dir: String, surah: Int): Map<Int, String>? = try {
        context.assets.open("quranpedia/$dir/$surah.json.gz").use { input ->
            val json = GZIPInputStream(input).bufferedReader(Charsets.UTF_8).readText()
            val obj = org.json.JSONObject(json)
            val out = HashMap<Int, String>(obj.length())
            val keys = obj.keys()
            while (keys.hasNext()) {
                val k = keys.next()
                val value = obj.optString(k, "")
                if (value.isNotBlank()) out[k.toIntOrNull() ?: continue] = value
            }
            out
        }
    } catch (t: Throwable) {
        null
    }

    /** سطر النسبة اللي بيتحط في البالونة وفي «عن التطبيق». */
    const val CREDIT = "إعراب القرآن — الدعاس · إرشاد العقل السليم (أبو السعود) — الموسوعة القرآنية quranpedia.net"
}
