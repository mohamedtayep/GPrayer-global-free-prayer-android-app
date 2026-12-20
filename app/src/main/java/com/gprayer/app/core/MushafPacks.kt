package com.gprayer.app.core

import android.content.Context
import org.json.JSONObject

/**
 * SPEC: the user's decision (20 Dec) - the printed pages travel as part packs rather than one
 * 130MB download: the first pack ships inside the app so the first launch reads offline, and the
 * rest are fetched from the repository's own release assets.
 *
 * A pack is one zip of page images named `NNN.webp`, and the manifest carries what the phone
 * needs to trust it: its pages, its bytes and its hash. A pack whose bytes or hash do not match
 * is never unpacked.
 *
 * The manifest is `assets/content/mushaf_packs.json`:
 *
 *     { "version": 1, "pages": 604, "format": "webp", "width": 1240,
 *       "parts": [ { "index": 1, "from": 1, "to": 11, "bytes": 2234567,
 *                    "sha256": "…", "url": "https://…/mushaf-001.zip",
 *                    "fallbackUrl": "", "bundled": true } ] }
 */
data class MushafPack(
    val index: Int,
    val from: Int,
    val to: Int,
    val bytes: Long,
    val sha256: String,
    val url: String,
    val fallbackUrl: String,
    val bundled: Boolean
) {
    val pageCount: Int get() = (to - from + 1).coerceAtLeast(0)
}

object MushafPacks {

    const val MANIFEST = "content/mushaf_packs.json"

    private var cache: List<MushafPack>? = null

    fun all(context: Context): List<MushafPack> {
        cache?.let { return it }
        val list = ArrayList<MushafPack>()
        try {
            val raw = Assets.text(context, MANIFEST) ?: return emptyList()
            val root = JSONObject(raw)
            val parts = root.optJSONArray("parts") ?: return emptyList()
            for (i in 0 until parts.length()) {
                val item = parts.optJSONObject(i) ?: continue
                val from = item.optInt("from", 0)
                val to = item.optInt("to", 0)
                if (from < 1 || to < from || to > MushafPages.PAGE_COUNT) continue
                list.add(
                    MushafPack(
                        index = item.optInt("index", i + 1),
                        from = from,
                        to = to,
                        bytes = item.optLong("bytes", 0L),
                        sha256 = item.optString("sha256"),
                        url = item.optString("url"),
                        fallbackUrl = item.optString("fallbackUrl"),
                        bundled = item.optBoolean("bundled", false)
                    )
                )
            }
        } catch (e: Exception) {
            return emptyList()
        }
        val sorted = list.sortedBy { it.index }
        cache = sorted
        return sorted
    }

    /** The pack that carries a page, or null when the manifest does not name one. */
    fun packOf(context: Context, page: Int): MushafPack? =
        all(context).firstOrNull { page in it.from..it.to }

    fun bundled(context: Context): List<MushafPack> = all(context).filter { it.bundled }
}
