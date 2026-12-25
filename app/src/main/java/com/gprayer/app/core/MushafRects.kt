package com.gprayer.app.core

import android.content.Context
import android.graphics.RectF
import org.json.JSONObject

/**
 * Where each verse sits on the printed page.
 *
 * SPEC (محمد): «تعبئة شفافة من غير أي حدود أو إطار» over the page image itself. The rectangles
 * are measured from the page images the app ships and downloads (1080x2160): the verse-number
 * rosettes are found on the page, the verses are read right to left and top to bottom, and a
 * verse that runs over more than one line gets one rectangle per line. They live in
 * `assets/mushaf/ayah-rects.json`, in the image's own pixels, so they scale with the drawing.
 */
object MushafRects {

    /** The coordinate space the rectangles are measured in. */
    // إحداثيات نسبية ٠..١ مبنية من الصفحات الحقيقية ١٠٨٠×٢٦١٢ — تشتغل مع أي مقاس صفحة،
    // والمدمجة والمنزّلة بقوا على نفس الهندسة.
    const val W = 1f
    const val H = 1f

    private var pages: Map<String, Map<String, List<RectF>>>? = null

    private fun load(context: Context): Map<String, Map<String, List<RectF>>> {
        pages?.let { return it }
        val out = HashMap<String, Map<String, List<RectF>>>()
        runCatching {
            val text = context.assets.open("mushaf/ayah-rects.json").bufferedReader().use { it.readText() }
            val root = JSONObject(text)
            val all = root.getJSONObject("pages")
            for (p in all.keys()) {
                val verseMap = all.getJSONObject(p)
                val verses = HashMap<String, List<RectF>>()
                for (v in verseMap.keys()) {
                    val arr = verseMap.getJSONArray(v)
                    val list = ArrayList<RectF>(arr.length())
                    for (i in 0 until arr.length()) {
                        val r = arr.getJSONArray(i)
                        list.add(
                            RectF(
                                r.getDouble(0).toFloat(), r.getDouble(1).toFloat(),
                                r.getDouble(2).toFloat(), r.getDouble(3).toFloat()
                            )
                        )
                    }
                    verses[v] = list
                }
                out[p] = verses
            }
        }
        pages = out
        return out
    }

    /** The verses that end on this page, in reading order. */
    fun verses(context: Context, page: Int): List<String> =
        load(context)[page.toString()]?.keys?.toList() ?: emptyList()

    /** The rectangles of one verse, in the page image's pixels. */
    fun of(context: Context, page: Int, verse: String): List<RectF> =
        load(context)[page.toString()]?.get(verse) ?: emptyList()

    /** The verse under a point of the page image, or null. */
    fun at(context: Context, page: Int, x: Float, y: Float): String? {
        val verses = load(context)[page.toString()] ?: return null
        for ((key, rects) in verses) {
            for (r in rects) if (r.contains(x, y)) return key
        }
        return null
    }

    /** The page that carries a verse: the first page whose verse list holds it. */
    fun pageOf(context: Context, verse: String): Int {
        val all = load(context)
        for (p in 1..MushafImages.PAGE_COUNT) {
            if (all[p.toString()]?.containsKey(verse) == true) return p
        }
        return 0
    }
}
