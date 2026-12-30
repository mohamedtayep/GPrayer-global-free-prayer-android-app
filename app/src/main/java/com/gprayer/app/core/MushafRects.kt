package com.gprayer.app.core

import android.content.Context
import android.graphics.RectF
import org.json.JSONObject

/**
 * Where each verse sits on the printed page.
 *
 * SPEC (محمد): «تعبئة شفافة من غير أي حدود أو إطار» over the page image itself. The rectangles
 * are measured from the page images the app ships and downloads (1080x2612) and stored relative
 * to the page (0..1), so they scale with any page size: the verse-number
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

    /** The printed text column of one page: where the line starts and ends on the paper. */
    private var columns: Map<String, Pair<Float, Float>>? = null

    private var pages: Map<String, Map<String, List<RectF>>>? = null

    /** المقاس اللي الخريطة اتعملت عليه (عرض، طول) — بتقرأه الشاشة عشان ترفض خريطة مش مطابقة. */
    private var declaredSize: Pair<Int, Int>? = null

    fun size(context: Context): Pair<Int, Int>? {
        load(context)
        return declaredSize
    }

    /** Read the map ahead of the first page, behind the first screen instead of in a draw. */
    fun warm(context: Context) {
        load(context)
        columns(context)
    }

    private fun columns(context: Context): Map<String, Pair<Float, Float>> {
        columns?.let { return it }
        val out = HashMap<String, Pair<Float, Float>>()
        runCatching {
            val text = context.assets.open("mushaf/ayah-rects.json").bufferedReader().use { it.readText() }
            val crop = JSONObject(text).optJSONObject("crop") ?: return@runCatching
            for (p in crop.keys()) {
                val arr = crop.optJSONArray(p) ?: continue
                if (arr.length() < 2) continue
                out[p] = arr.getDouble(0).toFloat() to arr.getDouble(1).toFloat()
            }
        }
        columns = out
        return out
    }

    /** The page's printed text column, in the same relative space as the rectangles. */
    fun crop(context: Context, page: Int): Pair<Float, Float>? = columns(context)[page.toString()]

    private fun load(context: Context): Map<String, Map<String, List<RectF>>> {
        pages?.let { return it }
        val out = HashMap<String, Map<String, List<RectF>>>()
        runCatching {
            val text = context.assets.open("mushaf/ayah-rects.json").bufferedReader().use { it.readText() }
            val root = JSONObject(text)
            // SPEC: الخريطة بتعلن نسختها ومساحتها. لو الملف مش نسخة ٢ ولا «relative»، بنرفضه
            // بدل ما نرسم على أرقام مش مفهومة — قبل كده كان أي ملف بيتقري كأنه نسبي.
            val version = root.optInt("version", 0)
            val space = root.optString("space", "")
            val declared = root.optJSONArray("size")
            if (declared != null && declared.length() >= 2) {
                declaredSize = declared.getInt(0) to declared.getInt(1)
            }
            if (version != 2 || space != "relative") {
                android.util.Log.e("GPrayerRects", "ayah-rects.json rejected: version=" + version + " space=" + space)
                pages = HashMap()
                return pages!!
            }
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
