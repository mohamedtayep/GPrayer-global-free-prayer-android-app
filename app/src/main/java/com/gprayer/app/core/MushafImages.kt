package com.gprayer.app.core

import android.content.Context
import java.io.File

/**
 * The printed page, as the King Fahd Complex prints it.
 *
 * SPEC (محمد): «بما إننا هناخد آيات كمرجع — خد تصميمه بالكامل». The reader now shows the
 * printed page itself, so there is nothing to justify: the page is the print. The images are
 * the Madani pages of the King Fahd Glorious Qur'an Printing Complex, published at
 * SakinaDevGroup/mushaf-madani-cdn (`light/p<n>.png`, 1080x2160) - the same source this app
 * used before 1.0.43, recorded in ATTRIBUTION.md - and they are downloaded once, page by page,
 * so the APK stays small.
 */
object MushafImages {

    const val PAGE_COUNT = 604

    private const val BASE = "https://raw.githubusercontent.com/SakinaDevGroup/mushaf-madani-cdn/main/light/p"

    /** A page is stored under its number, and the extension is whatever the download was. */
    fun dir(context: Context): File =
        File(context.filesDir, "mushaf-pages").apply { mkdirs() }

    fun file(context: Context, page: Int): File? {
        if (page !in 1..PAGE_COUNT) return null
        val dir = dir(context)
        for (ext in listOf("webp", "png", "jpg")) {
            val f = File(dir, "p$page.$ext")
            if (f.exists() && f.length() > 4096) return f
        }
        return null
    }

    fun isDownloaded(context: Context, page: Int): Boolean = file(context, page) != null

    fun downloadedCount(context: Context): Int =
        (1..PAGE_COUNT).count { isDownloaded(context, it) }

    fun url(page: Int): String = BASE + page + ".png"

    /** Saves the page's bytes. Returns the file, or null when the download failed. */
    fun save(context: Context, page: Int, bytes: ByteArray): File? {
        if (page !in 1..PAGE_COUNT || bytes.size < 4096) return null
        val target = File(dir(context), "p$page.png")
        return try {
            target.writeBytes(bytes)
            target
        } catch (e: Exception) {
            null
        }
    }

    fun delete(context: Context, page: Int) {
        file(context, page)?.delete()
    }

    fun totalBytes(context: Context): Long =
        dir(context).listFiles()?.sumOf { it.length() } ?: 0L
}
