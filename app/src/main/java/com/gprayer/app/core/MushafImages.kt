package com.gprayer.app.core

import android.content.Context
import org.json.JSONObject
import java.io.File
import java.security.MessageDigest

/**
 * The printed page, as it ships from SakinaDevGroup.
 *
 * SPEC (محمد): «القرار: (أ) — نكمّل على صور Sakina زي ما هي» و«الصفحة النهارية = الملف الأصلي من
 * المصدر كما هو… والصفحة الليلية = نفس ملف المصدر، والحبر الغامق فقط يتحول أبيض». So there is one
 * source and two of its own files per page: `light/p<n>.png` and `dark/p<n>.png`, 1080x2160,
 * used untouched. Each page is checked against its own SHA-256 before it is kept, and the CDN
 * mirror is only tried when the first host fails.
 */
object MushafImages {

    const val PAGE_COUNT = 604

    private const val LIGHT = "https://raw.githubusercontent.com/SakinaDevGroup/mushaf-tajweed-cdn/main/light/p"
    private const val DARK = "https://raw.githubusercontent.com/SakinaDevGroup/mushaf-tajweed-cdn/main/dark/p"
    private const val LIGHT_MIRROR = "https://cdn.jsdelivr.net/gh/SakinaDevGroup/mushaf-tajweed-cdn@main/light/p"
    private const val DARK_MIRROR = "https://cdn.jsdelivr.net/gh/SakinaDevGroup/mushaf-tajweed-cdn@main/dark/p"

    fun dir(context: Context): File =
        File(context.filesDir, "mushaf-pages").apply { mkdirs() }

    /** The page on disk: the night reading keeps its own file, because the ink is its own. */
    fun file(context: Context, page: Int, night: Boolean = false): File? {
        if (page !in 1..PAGE_COUNT) return null
        val dir = dir(context)
        val names = if (night) listOf("p${page}dark.png", "p$page.png") else listOf("p$page.png")
        for (name in names) {
            val f = File(dir, name)
            if (f.exists() && f.length() > 4096) return f
        }
        return null
    }

    fun isDownloaded(context: Context, page: Int, night: Boolean = false): Boolean =
        file(context, page, night) != null

    fun downloadedCount(context: Context): Int =
        (1..PAGE_COUNT).count { isDownloaded(context, it) }

    /** The hosts to try, in order. */
    fun urls(page: Int, night: Boolean): List<String> =
        if (night) listOf(DARK + page + ".png", DARK_MIRROR + page + ".png")
        else listOf(LIGHT + page + ".png", LIGHT_MIRROR + page + ".png")

    fun url(page: Int, night: Boolean = false): String = urls(page, night).first()

    private var manifest: Map<String, PageFact>? = null

    /** What the source publishes for one page: its SHA-256 and its size in bytes. */
    data class PageFact(val sha: String, val size: Long)

    private fun manifest(context: Context): Map<String, PageFact> {
        manifest?.let { return it }
        val out = HashMap<String, PageFact>()
        runCatching {
            val text = context.assets.open("mushaf/pages.json").bufferedReader().use { it.readText() }
            val root = JSONObject(text)
            for (theme in listOf("light", "dark")) {
                val t = root.optJSONObject(theme) ?: continue
                for (p in t.keys()) {
                    val row = t.getJSONObject(p)
                    out["$theme/$p"] = PageFact(row.getString("sha"), row.getLong("size"))
                }
            }
        }
        manifest = out
        return out
    }

    fun fact(context: Context, page: Int, night: Boolean): PageFact? =
        manifest(context)[(if (night) "dark" else "light") + "/" + page]

    fun expectedSha(context: Context, page: Int, night: Boolean): String? =
        fact(context, page, night)?.sha

    fun sha256(bytes: ByteArray): String {
        val d = MessageDigest.getInstance("SHA-256").digest(bytes)
        val sb = StringBuilder(d.size * 2)
        for (b in d) sb.append(String.format("%02x", b))
        return sb.toString()
    }

    /** Saves the page's bytes once they match the published digest. Null when they do not. */
    fun save(context: Context, page: Int, bytes: ByteArray, night: Boolean = false): File? {
        if (page !in 1..PAGE_COUNT || bytes.size < 4096) return null
        val want = expectedSha(context, page, night)
        if (want != null && sha256(bytes) != want) return null
        val target = File(dir(context), if (night) "p${page}dark.png" else "p$page.png")
        return try {
            target.writeBytes(bytes)
            target
        } catch (e: Exception) {
            null
        }
    }

    fun delete(context: Context, page: Int) {
        file(context, page, false)?.delete()
        file(context, page, true)?.delete()
    }

    fun totalBytes(context: Context): Long =
        dir(context).listFiles()?.sumOf { it.length() } ?: 0L
}
