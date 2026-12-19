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

    /**
     * The translation the reader picked, or nothing. There is deliberately no fallback to
     * another language: a page whose language has no pack reads the Arabic text, and a reader
     * who asked for French is never handed English words.
     */
    fun current(context: Context): TranslationInfo? {
        Prefs.init(context)
        val code = Prefs.translationLanguage
        if (code.isBlank()) return null
        index(context).firstOrNull { it.code == code && it.bundled }?.let { return it }
        // A downloaded pack is a translation the app can read; describe it the same way so the
        // page, the credit line and the direction rule do not care where the text came from.
        val pack = ContentPacks.quranTranslation(context, code) ?: return null
        if (!ContentPacks.isDownloaded(context, pack)) return null
        return TranslationInfo(
            code = pack.lang,
            nameAr = pack.translator,
            nameEn = pack.translator,
            direction = if (code == "ur") "RTL" else "LTR",
            translator = pack.translator,
            publisher = "",
            sizeBytes = pack.bytes,
            bundled = true,
            path = "",
            hasFootnotes = false,
            licenceUrl = "https://tanzil.net/trans/",
            version = ""
        )
    }

    /**
     * SPEC: the interface language is the page's language. A language whose translation ships
     * inside the app reads the page in it; Arabic reads the Uthmani text.
     */
    fun followLanguage(context: Context) {
        Prefs.init(context)
        val language = com.gprayer.app.core.LocaleHelper.tag()
        if (language == "ar") {
            Prefs.translationOn = false
            return
        }
        if (select(context, language)) {
            Prefs.translationOn = true
        } else {
            // No pack for this interface yet: the page reads Arabic, never another language.
            Prefs.translationOn = false
            Prefs.translationLanguage = ""
        }
    }

    fun select(context: Context, code: String): Boolean {
        Prefs.init(context)
        val bundled = info(context, code)?.bundled == true
        val pack = ContentPacks.quranTranslation(context, code)
        val downloaded = pack != null && ContentPacks.isDownloaded(context, pack)
        if (!bundled && !downloaded) return false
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
        val pack = if (target == null) ContentPacks.quranTranslation(context, code) else null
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
        } else if (pack != null) {
            // A downloaded pack keeps the shape the CDN serves: {"quran":[{"chapter","verse","text"}]}.
            try {
                val raw = ContentPacks.text(context, pack)
                val list = if (raw == null) null else JSONObject(raw).optJSONArray("quran")
                if (list != null) {
                    for (i in 0 until list.length()) {
                        val item = list.optJSONObject(i) ?: continue
                        val surah = item.optInt("chapter", 0)
                        val ayah = item.optInt("verse", 0)
                        if (surah !in 1..QuranMeta.SURAH_COUNT) continue
                        val row = data[surah - 1]
                        if (ayah < 1 || ayah > row.size) continue
                        row[ayah - 1] = item.optString("text", "")
                    }
                }
            } catch (e: Exception) {
                // Same rule as above: a broken pack leaves the language empty.
            }
        }
        val filled = Array(QuranMeta.SURAH_COUNT) { index ->
            Array(QuranMeta.ayahCounts[index]) { i -> data[index][i] ?: "" }
        }
        cache = filled
        cacheCode = code
        return filled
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
