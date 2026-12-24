package com.gprayer.app.core

import android.content.Context
import android.util.Log
import java.io.InputStream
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

    private const val TAG = "GpSources"

    private val cache = HashMap<String, Map<Int, String>>()

    fun text(context: Context, kind: String, surah: Int, ayah: Int): String? {
        val dir = if (kind == IRAB) irabSource else kind
        val key = "$dir:$surah"
        val table = cache[key] ?: load(context, dir, surah)?.also { cache[key] = it } ?: return null
        return table[ayah]
    }

    fun has(context: Context, kind: String, surah: Int, ayah: Int): Boolean =
        text(context, kind, surah, ayah) != null

    /**
     * SPEC (135) — السبب الحقيقي لرسالة «مفيش نص»:
     *
     * aapt2 بيعتبر لاحقة `.gz` علامة ضغط، فبيحط الملف **مفكوك** جوه الـAPK **وبيشيل اللاحقة**:
     * `assets/quranpedia/irab/1.json.gz` بيبقى في الـAPK اسمه `assets/quranpedia/irab/1.json`.
     * الكود القديم كان بيفتح الاسم بالـ`.gz` بس، فالملف مش موجود → FileNotFoundException →
     * الـcatch بياكلها ويرجّع null → «مفيش نص لهذه الآية في المصدر».
     *
     * الحل: بندوّر على الاسمين، وبنقرا بالبايتات: أول بايتين 1f 8b يبقى الملف مضغوط (زي ما هو
     * في مجلد الـassets وقت التطوير)، غير كده يبقى نص عادي (زي ما هو جوه الـAPK).
     */
    private fun load(context: Context, dir: String, surah: Int): Map<Int, String>? {
        // الترتيب: `.json.gzip` (الشكل اللي بيتبعت في الـAPK مضغوط) ثم `.json` (لو aapt2
        // فكّ الضغط وشال اللاحقة) ثم `.json.gz` (شكل الملفات وقت التطوير).
        for (name in listOf(
            "quranpedia/$dir/$surah.json.gzip",
            "quranpedia/$dir/$surah.json",
            "quranpedia/$dir/$surah.json.gz"
        )) {
            try {
                context.assets.open(name).use { input -> return parse(input) }
            } catch (missing: java.io.FileNotFoundException) {
                Log.w(TAG, "not in assets: $name")
            } catch (t: Throwable) {
                Log.e(TAG, "load failed: $name — " + t.javaClass.simpleName + ": " + t.message, t)
                return null
            }
        }
        Log.e(TAG, "load failed: no asset for $dir/$surah")
        return null
    }

    /** قراءة الملف نفسه بلا Android، عشان تتجرب في اختبار عادي. */
    fun parse(raw: InputStream): Map<Int, String> {
        val bytes = raw.readBytes()
        val json = if (bytes.size >= 2 && bytes[0] == 0x1f.toByte() && bytes[1] == 0x8b.toByte())
            GZIPInputStream(java.io.ByteArrayInputStream(bytes)).bufferedReader(Charsets.UTF_8).readText()
        else
            String(bytes, Charsets.UTF_8)
        val obj = org.json.JSONObject(json)
        val out = HashMap<Int, String>(obj.length())
        val keys = obj.keys()
        while (keys.hasNext()) {
            val k = keys.next()
            val value = obj.optString(k, "")
            if (value.isNotBlank()) out[k.toIntOrNull() ?: continue] = value
        }
        return out
    }

    /** سطر النسبة — كل نافذة بتعرض مصدرها بس (قرار محمد، ٢٥ ديسمبر). */
    const val CREDIT_IRAB = "إعراب القرآن — الدعاس · الموسوعة القرآنية quranpedia.net"
    const val CREDIT_BALAGHA = "إرشاد العقل السليم (أبو السعود) · الموسوعة القرآنية quranpedia.net"

    fun credit(kind: String): String = if (kind == IRAB) CREDIT_IRAB else CREDIT_BALAGHA

    /** سطر النسبة الكامل — لصفحة «عن التطبيق» اللي بتذكر المصدرين مع بعض. */
    const val CREDIT = "إعراب القرآن — الدعاس · إرشاد العقل السليم (أبو السعود) — الموسوعة القرآنية quranpedia.net"
}
