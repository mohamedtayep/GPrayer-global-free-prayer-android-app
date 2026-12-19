package com.gprayer.app.core

import android.content.Context
import org.json.JSONObject
import java.util.zip.GZIPInputStream

/**
 * The text the reader shows: an Uthmani (rasm) Hafs text. Search and tafsir stay on
 * [QuranRepository], keyed by surah and ayah, so the two never disagree about which verse is
 * which.
 *
 * Provenance, measured on 20 Dec 2026 and stated as it is:
 * - The bundled text is NOT quran-ws/quran-tajweed's editions/uthmani-hafs.json. Compared ayah
 *   by ayah: 2,715 of 6,236 identical, 3,521 different, and the difference is the tanween
 *   convention - ours uses the tone marks U+08F0/U+08F1/U+08F2 (2,901 / 1,807 / 1,935 uses,
 *   U+065E never), theirs uses U+065E and the standard U+064B..U+064D. That is the mark set
 *   associated with the King Fahd Complex's Uthmanic Hafs text.
 * - The exact upstream file this asset was made from is NOT recorded in this repository, so
 *   this comment does not claim one. It also means the quran-ws tajweed offsets do not apply
 *   to this text as they stand, and no tajweed pack ships until one is generated for it.
 * - Licence wording for the text is a pending item, not a claim: see THIRD-PARTY-NOTICES.md.
 */
object QuranDisplay {

    private var cache: Array<Array<String>>? = null
    private var cacheRiwaya: String? = null

    /** The asset each riwaya reads: same shape, same verse keys, different consonants. */
    /** SPEC: one riwaya ships — Hafs, the Uthmani text. */
    private fun assetFor(riwaya: String): String = "content/quran_uthmani"

    /**
     * Reads the whole text once, off the main thread, so the first surah opened is instant.
     * The call is idempotent: the same cache serves every later reader.
     */
    fun warm(context: Context) {
        try {
            load(context)
        } catch (e: Exception) {
            // A missing asset only means the first read pays later; nothing is broken here.
        }
    }

    private fun load(context: Context): Array<Array<String>> {
        val riwaya = Prefs.quranRiwaya
        if (cache != null && cacheRiwaya == riwaya) return cache!!
        val data = Array(QuranMeta.SURAH_COUNT) { arrayOfNulls<String>(QuranMeta.ayahCounts[it]) }
        var loaded = 0
        try {
            val text = readAsset(context, assetFor(riwaya))
            if (text != null) {
                run {
                    val root = JSONObject(text)
                    val ayahs = root.optJSONObject("ayahs") ?: JSONObject()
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
                        loaded++
                    }
                }
            }
        } catch (e: Exception) {
            loaded = 0
        }
        val filled = Array(QuranMeta.SURAH_COUNT) { index ->
            Array(QuranMeta.ayahCounts[index]) { i ->
                data[index][i] ?: QuranRepository.ayah(context, index + 1, i + 1)
            }
        }
        if (loaded == 0) return filled
        cache = filled
        cacheRiwaya = riwaya
        return filled
    }

    /** The build un-gzips bundled assets, so the plain file is read first. */
    private fun readAsset(context: Context, path: String): String? = try {
        context.assets.open("$path.json").bufferedReader().use { it.readText() }
    } catch (e: Exception) {
        try {
            context.assets.open("$path.json.gz").use { stream ->
                GZIPInputStream(stream).bufferedReader().use { it.readText() }
            }
        } catch (e2: Exception) {
            null
        }
    }

    /** True once the mushaf text is in memory: a caller with a deadline can ask first. */
    fun isWarm(): Boolean = cache != null

    fun surah(context: Context, surah: Int): List<String> {
        if (surah < 1 || surah > QuranMeta.SURAH_COUNT) return emptyList()
        return load(context)[surah - 1].toList()
    }

    fun ayah(context: Context, surah: Int, ayah: Int): String =
        surah(context, surah).getOrElse(ayah - 1) { "" }

    /** The basmala is not part of the first verse of a surah, so it is trimmed for display. */
    fun stripBasmala(context: Context, surah: Int, ayah: Int, text: String): String {
        if (surah == 1 || surah == 9 || ayah != 1) return text
        val basmala = ayah(context, 1, 1)
        if (basmala.isNotEmpty() && text.startsWith(basmala)) {
            return text.substring(basmala.length).trimStart()
        }
        // The same words in this edition, with its own marks.
        val plain = text.replace("\u06E1", "").replace("\u0670", "").replace("\u0652", "")
        if (plain.startsWith("بِسْمِ") && text.length > 30) {
            val cut = text.indexOf(" ٱلرَّحِيمِ")
            if (cut in 1 until text.length) return text.substring(cut + " ٱلرَّحِيمِ".length).trimStart()
        }
        return text
    }
}
