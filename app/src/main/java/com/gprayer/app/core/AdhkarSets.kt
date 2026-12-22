package com.gprayer.app.core

import android.content.Context
import org.json.JSONObject

/** One remembrance as the tasbih counts it: the words, how many times, and where it came from. */
data class TasbihDhikr(val text: String, val count: Int, val source: String)

/**
 * The two sets the tasbih counts, from Hisn al-Muslim, bundled offline.
 *
 * The evening set is the morning set with the source's own evening wording where the book gives
 * it, and without the remembrances the book ties to the morning alone. Nothing is reworded here:
 * the words come from the bundled text, and the split is data, not opinion.
 */
object AdhkarSets {

    private var cache: Pair<List<TasbihDhikr>, List<TasbihDhikr>>? = null

    fun morning(context: Context): List<TasbihDhikr> = load(context).first

    fun evening(context: Context): List<TasbihDhikr> = load(context).second

    private fun load(context: Context): Pair<List<TasbihDhikr>, List<TasbihDhikr>> {
        cache?.let { return it }
        val pair = try {
            val root = JSONObject(Assets.text(context, "tasbih_adhkar.json") ?: "{}")
            read(root, "morning") to read(root, "evening")
        } catch (e: Exception) {
            emptyList<TasbihDhikr>() to emptyList()
        }
        cache = pair
        return pair
    }

    private fun read(root: JSONObject, key: String): List<TasbihDhikr> {
        val array = root.optJSONArray(key) ?: return emptyList()
        val out = ArrayList<TasbihDhikr>(array.length())
        for (i in 0 until array.length()) {
            val item = array.optJSONObject(i) ?: continue
            val text = item.optString("text")
            if (text.isBlank()) continue
            out.add(
                TasbihDhikr(
                    text = text,
                    count = item.optInt("count", 1).coerceAtLeast(1),
                    source = item.optString("source")
                )
            )
        }
        return out
    }
}
