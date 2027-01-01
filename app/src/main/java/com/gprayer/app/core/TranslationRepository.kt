package com.gprayer.app.core

import android.content.Context
import org.json.JSONObject

/**
 * SPEC: the translation is a chosen language, not a hard-wired English text. The index lists
 * every language with its direction, translator, publisher and licence; the two biggest
 * audiences (English, Indonesian) ship inside the app, the rest are offered as downloads and
 * are simply absent until fetched — a language that is not on the device says so, it never
 * falls back to another language's words.
 */
data class TranslationInfo(
    val code: String,
    val nameAr: String,
    val nameEn: String,
    val direction: String,
    val translator: String,
    val publisher: String,
    val sizeBytes: Long,
    val bundled: Boolean,
    val path: String,
    val hasFootnotes: Boolean,
    val licenceUrl: String,
    val version: String
) {
    val isRtl: Boolean get() = direction.equals("RTL", ignoreCase = true)
}

object TranslationRepository {

    private var indexCache: List<TranslationInfo>? = null
    private var cache: Array<Array<String>>? = null
    private var cacheCode: String? = null

    fun index(context: Context): List<TranslationInfo> {
        indexCache?.let { return it }
        val list = ArrayList<TranslationInfo>()
        try {
            val root = JSONObject(Assets.text(context, "translations_index.json") ?: "{}")
            val items = root.optJSONArray("translations") ?: return emptyList()
            // The index marks what ships inside the app once, at the top, not per language.
            val bundledCodes = ArrayList<String>()
            root.optJSONObject("bundled")?.optJSONArray("codes")?.let { codes ->
                for (i in 0 until codes.length()) bundledCodes.add(codes.optString(i))
            }
            for (i in 0 until items.length()) {
                val item = items.optJSONObject(i) ?: continue
                val licence = item.optJSONObject("licence")
                val code = item.optString("code")
                list.add(
                    TranslationInfo(
                        code = code,
                        nameAr = item.optString("name_ar"),
                        nameEn = item.optString("name_en"),
                        direction = item.optString("direction", "LTR"),
                        translator = item.optString("translator"),
                        publisher = item.optString("publisher"),
                        sizeBytes = item.optLong("size_bytes", 0L),
                        bundled = item.optBoolean("bundled", false) || code in bundledCodes,
                        path = item.optString("path"),
                        hasFootnotes = item.optBoolean("has_footnotes", false),
                        licenceUrl = licence?.optString("url").orEmpty(),
                        version = item.optString("version")
                    )
                )
            }
        } catch (e: Exception) {
            return emptyList()
        }
        indexCache = list
        return list
    }

    fun info(context: Context, code: String): TranslationInfo? = index(context).firstOrNull { it.code == code }

    /** The language the reader picked; English when nothing is chosen or the choice is gone. */
    fun current(context: Context): TranslationInfo? {
        Prefs.init(context)
        val code = Prefs.translationLanguage
        val all = index(context)
        val ui = packForLanguage(com.gprayer.app.core.LocaleHelper.tag())
        return all.firstOrNull { it.code == code && it.bundled }
            // ما دام المستخدم ماختارش حاجة، نسخة المصحف تتبع لغة الواجهة
            ?: all.firstOrNull { it.code == ui && it.bundled }
            ?: all.firstOrNull { it.code == "en" }
            ?: all.firstOrNull()
    }

    /**
     * SPEC: the interface language is the page's language. A language whose translation ships
     * inside the app reads the page in it; Arabic reads the Uthmani text.
     */
    /**
     * The pack that speaks an interface language, or null when the language reads the Uthmani
     * text itself (Arabic) or has no pack at all.
     *
     * SPEC: «اللغة تتوحّد على اللي المستخدم اختاره» — لكل لغة في الواجهة ترجمتها، مش عربي
     * ولا إنجليزي بديل. أندرويد بيسمّي الإندونيسي `in` والحزمة اسمها `id`، فده التحويل الوحيد.
     */
    fun packForLanguage(tag: String): String? = when (tag) {
        "ar" -> null
        "in" -> "id"
        else -> tag
    }

    /** Does this interface language have a bundled mushaf text of its own? */
    fun hasPackFor(context: Context, tag: String): Boolean {
        val pack = packForLanguage(tag) ?: return false
        return info(context, pack)?.bundled == true
    }

    fun followLanguage(context: Context) {
        Prefs.init(context)
        val language = com.gprayer.app.core.LocaleHelper.tag()
        val pack = packForLanguage(language)
        if (pack == null || !select(context, pack)) {
            // عربي = النص العثماني. لغة بلا حزمة (الكورية) ما بتاخدش عربي ولا إنجليزي بديل:
            // تفضل على النص العثماني لحد ما توصل حزمتها.
            Prefs.translationOn = false
            Prefs.translationPrimary = false
            return
        }
        Prefs.translationOn = true
        // قرار محمد (٢٩ ديسمبر): صفحة المصحف النصي تتقرأ بلغة الواجهة نفسها، مش عربي
        // وترجمة تحت كل آية. الحزمة المدمجة بنفس كود اللغة = الصفحة بلغتها.
        Prefs.translationPrimary = true
    }

    /**
     * قرار محمد (٢٩ ديسمبر): أول تشغيل، أو لغة اتغيّرت قبل كده وما اتنفّذش عليها الربط —
     * المصحف النصي يتبع لغة الواجهة لوحدَه. لو المستخدم شغّل الترجمة بنفسه (أي حزمة)
     * سيب اختياره زي ما هو، ولو مفيش حزمة للغة دي سيب النص العثماني.
     */
    fun ensureLanguageTranslation(context: Context) {
        Prefs.init(context)
        val pack = packForLanguage(LocaleHelper.tag())
        // عربي (أو لغة بلا حزمة): النص العثماني، ومفيش ترجمة بتتفرض.
        if (pack == null) {
            Prefs.translationOn = false
            return
        }
        // المستخدم اختار حزمة تانية بنفسه (غير لغة الواجهة) — اختياره بيفضل.
        val stored = Prefs.translationLanguage
        val userPickedAnother = Prefs.translationOn && stored.isNotBlank() && stored != pack &&
            info(context, stored)?.bundled == true
        if (userPickedAnother) return
        // كود قديم مش موجود في الفهرس، أو الترجمة مقفولة، أو الحزمة مش مطابقة للغة الواجهة:
        // نربط الصفحة بلغة الواجهة من جديد.
        followLanguage(context)
    }

    /** سطر تشخيصي واحد عند فتح القارئ — قرار محمد (٢٩ ديسمبر). */
    fun debugLine(context: Context): String {
        Prefs.init(context)
        val tag = LocaleHelper.tag()
        val pack = packForLanguage(tag)
        val stored = Prefs.translationLanguage.ifBlank { "-" }
        val current = current(context)?.code ?: "-"
        return "lang=$tag pack=$pack bundled=${pack != null && hasPackFor(context, tag)} " +
            "translationOn=${Prefs.translationOn} stored=$stored current=$current primary=${Prefs.translationPrimary}"
    }

    fun select(context: Context, code: String): Boolean {
        Prefs.init(context)
        val target = info(context, code) ?: return false
        if (!target.bundled) return false
        Prefs.translationLanguage = code
        cache = null
        cacheCode = null
        return true
    }

    /** Where the app shows its attribution: translator and publisher, as the licence requires. */
    fun credit(context: Context): String {
        val current = current(context) ?: return ""
        val publisher = current.publisher.takeIf { it.isNotBlank() }
        return if (publisher != null) "${current.translator} · $publisher" else current.translator
    }

    private fun load(context: Context, code: String): Array<Array<String>> {
        if (cache != null && cacheCode == code) return cache!!
        val data = Array(QuranMeta.SURAH_COUNT) { arrayOfNulls<String>(QuranMeta.ayahCounts[it]) }
        val target = info(context, code)?.takeIf { it.bundled }
        if (target != null) {
            try {
                val raw = Assets.unxz(context, target.path.removePrefix("assets/content/"))
                val ayahs = JSONObject(raw).optJSONObject("ayahs")
                if (ayahs != null) {
                    val keys = ayahs.keys()
                    while (keys.hasNext()) {
                        val key = keys.next()
                        val parts = key.split(':')
                        if (parts.size != 2) continue
                        val surah = parts[0].toIntOrNull() ?: continue
                        val ayah = parts[1].toIntOrNull() ?: continue
                        if (surah !in 1..QuranMeta.SURAH_COUNT) continue
                        val row = data[surah - 1]
                        if (ayah < 1 || ayah > row.size) continue
                        row[ayah - 1] = ayahs.optString(key, "")
                    }
                }
            } catch (e: Exception) {
                // An unreadable pack leaves the language empty rather than borrowing another's text.
            }
        }
        val filled = Array(QuranMeta.SURAH_COUNT) { index ->
            Array(QuranMeta.ayahCounts[index]) { i -> data[index][i] ?: "" }
        }
        cache = filled
        cacheCode = code
        return filled
    }

    /**
     * البحث في الترجمة المختارة بلغتها (قرار محمد): المصحف النصي بيفتح بلغة المستخدم،
     * فالبحث بيشتغل على اللغة اللي المصحف معروض بيها والنتيجة بتظهر بلغتها بس — مفيش
     * عرض مزدوج. التطبيع بيتحسب مرة لكل ترجمة ويفضل في الكاش، مش مع كل حرف.
     */
    private var searchCache: Array<Array<String>>? = null
    private var searchCacheCode: String? = null

    fun search(context: Context, query: String, limit: Int = 80): List<Triple<Int, Int, String>> {
        val info = current(context) ?: return emptyList()
        val needle = AppIndex.normalize(query)
        if (needle.length < 2) return emptyList()
        val raw = load(context, info.code)
        if (searchCacheCode != info.code || searchCache == null) {
            searchCache = Array(raw.size) { surah ->
                Array(raw[surah].size) { ayah -> AppIndex.normalize(raw[surah][ayah]) }
            }
            searchCacheCode = info.code
        }
        val norm = searchCache ?: return emptyList()
        val out = ArrayList<Triple<Int, Int, String>>()
        for (surah in raw.indices) {
            val rows = raw[surah]
            val normRows = norm.getOrNull(surah) ?: continue
            for (index in rows.indices) {
                if (normRows.getOrNull(index)?.contains(needle) == true) {
                    out.add(Triple(surah + 1, index + 1, rows[index]))
                    if (out.size >= limit) return out
                }
            }
        }
        return out
    }

    fun ayah(context: Context, surah: Int, ayah: Int): String {
        return try {
            val code = current(context)?.code ?: return ""
            load(context, code).getOrNull(surah - 1)?.getOrNull(ayah - 1).orEmpty()
        } catch (e: Exception) {
            ""
        }
    }

    fun creditLegacy(): String = "M. Pickthall (1930), public domain"
}
