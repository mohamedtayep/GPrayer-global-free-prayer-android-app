package com.gprayer.app.core

import android.content.Context

data class HadithChapter(val id: Int, val title: String, val first: Int, val last: Int)
data class HadithCollection(val key: String, val name: String, val count: Int, val chapters: List<HadithChapter>)

/**
 * Sahih al-Bukhari, Sahih Muslim and the four Sunan, read from the bundled tables.
 * Only the chapter the user opened is decoded and kept, so memory stays flat.
 */
object HadithRepository {

    private var cache: List<HadithCollection>? = null
    private var lastKey: String? = null
    private var lastChapter = -1
    private var lastItems: List<Pair<Int, String>> = emptyList()

    fun collections(context: Context): List<HadithCollection> {
        cache?.let { return it }
        val names = LinkedHashMap<String, Pair<String, Int>>()
        val chapters = LinkedHashMap<String, MutableList<HadithChapter>>()
        context.assets.open("content/hadith_meta.txt").bufferedReader().useLines { lines ->
            for (line in lines) {
                if (line.isEmpty()) continue
                val f = line.split('\t')
                if (f[0] == "B" && f.size >= 4) {
                    names[f[1]] = f[2] to (f[3].toIntOrNull() ?: 0)
                    chapters[f[1]] = ArrayList()
                } else if (f[0] == "K" && f.size >= 6) {
                    chapters[f[1]]?.add(
                        HadithChapter(
                            id = f[2].toIntOrNull() ?: 0,
                            title = f[3],
                            first = f[4].toIntOrNull() ?: 0,
                            last = f[5].toIntOrNull() ?: 0
                        )
                    )
                }
            }
        }
        val list = names.map { (key, meta) ->
            HadithCollection(key, meta.first, meta.second, chapters[key] ?: emptyList())
        }
        cache = list
        return list
    }

    fun collection(context: Context, key: String): HadithCollection? =
        collections(context).firstOrNull { it.key == key }

    fun chapter(context: Context, key: String, chapterId: Int): HadithChapter? =
        collection(context, key)?.chapters?.firstOrNull { it.id == chapterId }

    /** Hadith of one chapter as (number, text), decoded on demand. */
    fun hadiths(context: Context, key: String, chapterId: Int): List<Pair<Int, String>> {
        if (key == lastKey && chapterId == lastChapter) return lastItems
        val out = ArrayList<Pair<Int, String>>(64)
        val text = Assets.unxz(context, "hadith_$key.xz")
        var inside = false
        for (line in text.lineSequence()) {
            if (line.startsWith("#K\t")) {
                inside = line.substring(3).toIntOrNull() == chapterId
                continue
            }
            if (!inside || line.isEmpty()) continue
            val tab = line.indexOf('\t')
            if (tab <= 0) continue
            out.add((line.substring(0, tab).toIntOrNull() ?: 0) to line.substring(tab + 1))
        }
        lastKey = key
        lastChapter = chapterId
        lastItems = out
        return out
    }

    /** Book names in the language on screen; the Arabic titles come from the data. */
    fun displayName(context: Context, key: String, arabicName: String): String {
        if (LocaleHelper.tag() != "en") return arabicName
        return when (key) {
            "bukhari" -> "Sahih al-Bukhari"
            "muslim" -> "Sahih Muslim"
            "abudawud" -> "Sunan Abu Dawud"
            "tirmidhi" -> "Jami' at-Tirmidhi"
            "nasai" -> "Sunan an-Nasa'i"
            "ibnmajah" -> "Sunan Ibn Majah"
            else -> arabicName
        }
    }

    data class Hit(
        val collection: String,
        val collectionName: String,
        val chapter: Int,
        val number: Int,
        val text: String
    )

    /**
     * One pass per book over the already-decompressed text. The old path called
     * [hadiths] for every chapter, which decompressed the whole book each time.
     */
    fun search(context: Context, query: String, limit: Int = 150): List<Hit> {
        val needle = AppIndex.normalize(query).trim()
        if (needle.length < 2) return emptyList()
        val out = ArrayList<Hit>(minOf(limit, 200))
        for (collection in collections(context)) {
            val body = try {
                Assets.unxz(context, "hadith_" + collection.key + ".xz")
            } catch (e: Exception) {
                continue
            }
            var chapter = 0
            for (line in body.lineSequence()) {
                if (line.startsWith("#K\t")) {
                    chapter = line.substring(3).toIntOrNull() ?: chapter
                    continue
                }
                if (line.isEmpty()) continue
                val tab = line.indexOf('\t')
                if (tab <= 0) continue
                val text = line.substring(tab + 1)
                if (AppIndex.normalize(text).contains(needle)) {
                    out.add(
                        Hit(
                            collection.key,
                            collection.name,
                            chapter,
                            line.substring(0, tab).toIntOrNull() ?: 0,
                            text
                        )
                    )
                    if (out.size >= limit) return out
                }
            }
        }
        return out
    }
}
