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

    private var cache: List<List<TasbihDhikr>>? = null

    fun morning(context: Context): List<TasbihDhikr> = load(context)[0]

    fun evening(context: Context): List<TasbihDhikr> = load(context)[1]

    /** The sleep remembrances: the same chapter the adhkar screen carries, word for word. */
    fun sleep(context: Context): List<TasbihDhikr> = load(context)[2]

    /** الأذكار بعد السلام من الصلاة: نفس فصل حصن المسلم، بالكلمات زي ما هي. */
    fun afterPrayer(context: Context): List<TasbihDhikr> = load(context)[3]

    /** Everything, for the random set: morning, evening and sleep together. */
    fun all(context: Context): List<TasbihDhikr> = load(context).flatten()

    private fun load(context: Context): List<List<TasbihDhikr>> {
        cache?.let { return it }
        val sets = try {
            val root = JSONObject(Assets.text(context, "tasbih_adhkar.json") ?: "{}")
            listOf(read(root, "morning"), read(root, "evening"), read(root, "sleep"), read(root, "afterPrayer"))
        } catch (e: Exception) {
            listOf(emptyList<TasbihDhikr>(), emptyList(), emptyList(), emptyList())
        }
        cache = sets
        return sets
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
