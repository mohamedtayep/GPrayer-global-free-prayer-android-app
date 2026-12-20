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
    val licenceName: String,
    val version: String
) {
    val isRtl: Boolean get() = direction.equals("RTL", ignoreCase = true)
}

object TranslationRepository {

    /** The most language packs kept in memory; the search walks past more than this. */
    private const val MAX_PACKS = 6

    private var indexCache: List<TranslationInfo>? = null

    /** Six packs at most: the search reads all 22 in turn, and only the recent ones stay. */
    private val packs = object : java.util.LinkedHashMap<String, Array<Array<String>>>(8, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, Array<Array<String>>>): Boolean =
            size > MAX_PACKS
    }

    /** The Arabic-script languages folded for search, dropped in the same order and for the same reason. */
    private val folded = object : java.util.LinkedHashMap<String, Array<Array<String>>>(8, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, Array<Array<String>>>): Boolean =
            size > MAX_PACKS
    }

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
                        // SPEC: the list shows every language's licence by name, not by its URL.
                        licenceName = licence?.optString("name").orEmpty(),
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
            licenceName = "",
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
        return true
    }

    /** Where the app shows its attribution: translator and publisher, as the licence requires. */
    fun credit(context: Context): String {
        val current = current(context) ?: return ""
        val publisher = current.publisher.takeIf { it.isNotBlank() }
        return if (publisher != null) "${current.translator} · $publisher" else current.translator
    }

    private fun load(context: Context, code: String): Array<Array<String>> {
        synchronized(packs) { packs[code] }?.let { return it }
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
        synchronized(packs) { packs[code] = filled }
        return filled
    }

    /** Test hook: a suite that changes the chosen edition must not read the one before it. */
    fun clearLoadedPacks() {
        synchronized(packs) { packs.clear() }
    }

    fun ayah(context: Context, surah: Int, ayah: Int): String {
        return try {
            val code = current(context)?.code ?: return ""
            load(context, code).getOrNull(surah - 1)?.getOrNull(ayah - 1).orEmpty()
        } catch (e: Exception) {
            ""
        }
    }

    /**
     * SPEC (the user's decision, 20 Dec): the stored text is never touched. What the screen shows
     * is cleaned: every digit is Latin, and a bracketed footnote reference is dropped instead of
     * standing in the middle of a sentence. The reader of an English page sees English.
     */
    /** How many characters of a leading «(١)» / «[1]» / «﴿١﴾» reference to drop. */
    private fun dropLeadingReference(text: String): Int {
        var i = 0
        while (i < text.length && text[i].isWhitespace()) i++
        if (i >= text.length) return 0
        val open = text[i]
        val close = when (open) {
            '(' -> ')'
            '[' -> ']'
            '\uFD3E' -> '\uFD3F'
            else -> return 0
        }
        var j = i + 1
        var digits = 0
        while (j < text.length && text[j] != close) {
            val c = text[j]
            val isDigit = c.isDigit() || c in '\u0660'..'\u0669' || c in '\u06F0'..'\u06F9'
            if (!isDigit && !c.isWhitespace() && c != '-' && c != ':') return 0
            if (isDigit) digits++
            j++
        }
        if (j >= text.length || digits == 0) return 0
        j++
        while (j < text.length && text[j].isWhitespace()) j++
        return j
    }

    fun forDisplay(text: String): String {
        if (text.isEmpty()) return text
        // A pack that numbers its verses in front of the words shows the reader a reference the
        // page already carries in its own mark: the leading reference is dropped, whatever
        // brackets it uses and whatever digits it is written in.
        val start = dropLeadingReference(text)
        val out = StringBuilder(text.length - start)
        var i = start
        while (i < text.length) {
            val c = text[i]
            if (c == '[' || c == '\uFD3E') {
                // A reference is a bracket holding nothing but digits and spaces.
                val close = when (c) {
                    '[' -> ']'
                    '\uFD3E' -> '\uFD3F'
                    else -> ']'
                }
                var j = i + 1
                var digitsOnly = true
                while (j < text.length && text[j] != close) {
                    if (!text[j].isDigit() && !text[j].isWhitespace()) { digitsOnly = false; break }
                    j++
                }
                if (digitsOnly && j < text.length) { i = j + 1; continue }
            }
            out.append(when (c) {
                in '\u0660'..'\u0669' -> '0' + (c - '\u0660')
                in '\u06F0'..'\u06F9' -> '0' + (c - '\u06F0')
                else -> c
            })
            i++
        }
        return out.toString().replace("  ", " ").trim()
    }

    fun creditLegacy(): String = "M. Pickthall (1930), public domain"

    /** One match in one language, with the ayah it belongs to. */
    data class Hit(val surah: Int, val ayah: Int, val text: String, val language: String)

    /** The bundled languages written in Arabic script; the rest are searched as plain text. */
    private val arabicScript = setOf("ur", "fa")

    /**
     * SPEC: one search box covers the whole library. The Quran text is searched first, then
     * every translation that ships inside the app, each hit carrying its language so the row
     * can say where it came from. Nothing here touches the network.
     *
     * A Latin-script language is compared case-insensitively on the text itself, so a keystroke
     * does not build 6,236 normalised strings per language; the two Arabic-script languages are
     * folded once and kept.
     */
    fun search(context: Context, query: String, limit: Int = 40, perLanguage: Int = 6): List<Hit> {
        val needle = query.trim()
        if (needle.length < 2) return emptyList()
        val out = ArrayList<Hit>()
        for (info in index(context)) {
            if (!info.bundled) continue
            val rows = try {
                load(context, info.code)
            } catch (e: Exception) {
                continue
            }
            val arabic = info.code in arabicScript
            val foldedNeedle = if (arabic) AppIndex.normalize(needle) else needle
            if (foldedNeedle.length < 2) continue
            val foldedRows = if (arabic) folded(context, info.code) else null
            var found = 0
            var stop = false
            for (s in rows.indices) {
                val row = rows[s]
                for (a in row.indices) {
                    val text = row[a]
                    if (text.isEmpty()) continue
                    val hit = if (foldedRows != null) {
                        foldedRows[s][a].contains(foldedNeedle)
                    } else {
                        text.contains(needle, ignoreCase = true)
                    }
                    if (hit) {
                        out.add(Hit(s + 1, a + 1, text, info.nameAr.ifBlank { info.nameEn }))
                        found++
                        if (found >= perLanguage || out.size >= limit) {
                            stop = true
                            break
                        }
                    }
                }
                if (stop) break
            }
            if (out.size >= limit) break
        }
        return out
    }

    private fun folded(context: Context, code: String): Array<Array<String>> {
        synchronized(folded) { folded[code] }?.let { return it }
        val rows = load(context, code)
        val out = Array(rows.size) { s -> Array(rows[s].size) { a -> AppIndex.normalize(rows[s][a]) } }
        synchronized(folded) { folded[code] = out }
        return out
    }

    /**
     * SPEC: the search reads languages the reader may never open again, so the system can ask for
     * that memory back at any point; the next search simply reads the packs off the disk again.
     */
    fun trimMemory() {
        synchronized(packs) { packs.clear() }
        synchronized(folded) { folded.clear() }
    }
}
