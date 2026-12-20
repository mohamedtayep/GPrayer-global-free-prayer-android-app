package com.gprayer.app.core

import android.content.Context
import org.json.JSONObject

/**
 * SPEC: tafsir sheet — the Muyassar commentary and Wahidi's occasions of revelation,
 * both read from the packs bundled in the APK. Nothing here goes to the network.
 *
 * Data: quranpedia.net dump 2026-08-10. The credit line is part of the licence, so it is
 * exposed here and printed in the sheet's footer.
 */
object TafsirPack {

    /** The licence line, printed at the foot of every sheet. */
    const val CREDIT = "البيانات من الموسوعة القرآنية quranpedia.net — نسخة 2026-08-10"

    /** The Latin half of the credit, kept apart so the bidi reordering cannot scramble it. */
    const val CREDIT_LATIN = "quranpedia.net — dump 2026-08-10"

    private var tafsir: Map<String, String>? = null
    private var asbab: Map<String, String>? = null

    private fun load(context: Context, name: String): Map<String, String> {
        val out = HashMap<String, String>(7000)
        try {
            val root = JSONObject(Assets.unxz(context, name))
            val ayahs = root.optJSONObject("ayahs") ?: return out
            for (key in ayahs.keys()) {
                val body = ayahs.optString(key, "").trim()
                if (body.isNotEmpty()) out[key] = body
            }
        } catch (e: Exception) {
            // A pack that cannot be read leaves the sheet empty instead of crashing the reader.
        }
        return out
    }

    private fun tafsirMap(context: Context): Map<String, String> =
        tafsir ?: load(context, "tafsir_muyassar.json.xz").also { tafsir = it }

    private fun asbabMap(context: Context): Map<String, String> =
        asbab ?: load(context, "asbab_wahidi.json.xz").also { asbab = it }

    private fun key(surah: Int, ayah: Int) = "$surah:$ayah"

    /**
     * SPEC: the user's decision (20 Dec) - the sheet shows the commentary the reader chose from
     * the library, bundled or downloaded. When that pack is not on the phone (or does not cover
     * the verse) the bundled Muyassar answers, so the sheet is never empty for a missing pack.
     */
    fun tafsir(context: Context, surah: Int, ayah: Int): String? {
        val source = TafsirLibrary.current(context)
        if (source != null && source.key != TafsirSources.MUYASSAR) {
            val chosen = TafsirLibrary.text(context, source, surah, ayah)
            if (chosen != null) return chosen
        }
        return tafsirMap(context)[key(surah, ayah)]
    }

    fun asbab(context: Context, surah: Int, ayah: Int): String? =
        asbabMap(context)[key(surah, ayah)]

    /** The occasions tab only exists for the 564 verses Wahidi covers. */
    fun hasAsbab(context: Context, surah: Int, ayah: Int): Boolean =
        asbab(context, surah, ayah) != null

    fun tafsirCount(context: Context): Int = tafsirMap(context).size

    fun asbabCount(context: Context): Int = asbabMap(context).size
}
