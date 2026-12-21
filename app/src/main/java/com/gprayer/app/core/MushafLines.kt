package com.gprayer.app.core

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject
import java.io.ByteArrayOutputStream
import java.util.zip.GZIPInputStream

/**
 * The printed lines of the Madinah mushaf: 604 pages, fifteen lines each, in the order the
 * KFGQPC print sets them. Each line carries the verses it holds, so a line break is the
 * print's break and not a wrap the device decided.
 */
object MushafLines {

    /** One printed line: its kind ('h' surah band, 'b' basmala, 't' text) and its verses. */
    class Line(val kind: Char, val segments: List<Triple<String, String, String>>) {
        /** The whole line as one string, for measuring it, with the verse numbers it carries. */
        val flat: String = segments.joinToString(" ") { it.second + if (it.third.isNotEmpty()) " " + it.third else "" }
    }

    private var pages: List<List<Line>>? = null

    @Synchronized
    private fun all(context: Context): List<List<Line>>? {
        pages?.let { return it }
        val loaded = try {
            val raw = try {
                context.assets.open("content/mushaf_lines.json").use { it.readBytes() }
            } catch (e: Exception) {
                GZIPInputStream(context.assets.open("content/mushaf_lines.json.gz")).use { input ->
                    ByteArrayOutputStream().also { input.copyTo(it) }.toByteArray()
                }
            }
            val root = JSONObject(String(raw, Charsets.UTF_8))
            val array = root.getJSONArray("pages")
            val out = ArrayList<List<Line>>(array.length())
            for (i in 0 until array.length()) {
                val pageArray = array.getJSONArray(i)
                val lines = ArrayList<Line>(pageArray.length())
                for (j in 0 until pageArray.length()) {
                    val line = pageArray.getJSONObject(j)
                    val kind = line.optString("k", "t").firstOrNull() ?: 't'
                    val segs = ArrayList<Triple<String, String, String>>()
                    val x = line.optJSONArray("x")
                    if (x != null) for (k in 0 until x.length()) {
                        val item = x.opt(k)
                        if (item is JSONArray) {
                            segs.add(Triple(item.optString(0), item.optString(1), item.optString(2)))
                        } else if (item != null) {
                            segs.add(Triple("", item.toString(), ""))
                        }
                    }
                    lines.add(Line(kind, segs))
                }
                out.add(lines)
            }
            out
        } catch (e: Exception) {
            null
        }
        pages = loaded
        return loaded
    }

    /** The lines of one page, or null when the pack is missing and the reader falls back. */
    fun of(context: Context, page: Int): List<Line>? {
        val all = all(context) ?: return null
        if (page < 1 || page > all.size) return null
        return all[page - 1].takeIf { it.isNotEmpty() }
    }

    fun pageCount(context: Context): Int = all(context)?.size ?: 0
}
