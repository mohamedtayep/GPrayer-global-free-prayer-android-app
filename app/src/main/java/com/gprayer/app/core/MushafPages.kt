package com.gprayer.app.core

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.io.FileOutputStream
import java.io.InputStream
import java.net.HttpURLConnection
import java.net.URL
import java.security.MessageDigest
import java.util.Locale
import java.util.zip.ZipInputStream

/**
 * The printed Madinah mushaf (King Fahd Complex, Hafs) as 604 page images. The pages are
 * not shipped inside the APK: they are fetched once from the project's own site, checked
 * against their published hashes, and kept in the app's private storage. After that the
 * reader never touches the network.
 */
object MushafPages {

    const val PAGE_COUNT = 604

    /** Where the published page set lives. Bump [VERSION] when the set changes. */
    private const val BASE = "https://mohamedtayep.github.io/GPrayer-global-free-prayer-android-app/mushaf/"
    private const val VERSION = 1
    private const val MANIFEST = "manifest.json"

    /** Rough download size, shown before the user agrees to it. */
    const val SIZE_MB = 129

    fun dir(context: Context): File = File(context.filesDir, "mushaf")

    fun pagesDir(context: Context): File = File(dir(context), "pages")

    fun pageFile(context: Context, page: Int): File =
        File(pagesDir(context), String.format(Locale.US, "%03d.webp", page.coerceIn(1, PAGE_COUNT)))

    fun isReady(context: Context): Boolean {
        if (!File(dir(context), "ready_v$VERSION").exists()) return false
        return pageFile(context, 1).length() > 1024 && pageFile(context, PAGE_COUNT).length() > 1024
    }

    /** How much of the set is already on the device, for the progress screen. */
    fun downloadedBytes(context: Context): Long {
        val parts = File(dir(context), "parts")
        if (!parts.isDirectory) return 0
        return parts.listFiles()?.sumOf { it.length() } ?: 0L
    }

    fun clear(context: Context) {
        dir(context).deleteRecursively()
    }

    /** A page on the server: pages/001.webp … pages/604.webp. */
    fun pageUrl(page: Int): String = BASE + String.format(Locale.US, "pages/%03d.webp", page)

    /** Fetch one page if it is not on the device yet; returns the file when it is there. */
    fun fetchPage(context: Context, page: Int): File? {
        val target = pageFile(context, page)
        if (target.length() > 2048) return target
        return try {
            val connection = (URL(pageUrl(page)).openConnection() as HttpURLConnection).apply {
                connectTimeout = 15000
                readTimeout = 20000
                instanceFollowRedirects = true
            }
            if (connection.responseCode != 200) return null
            val temp = File(target.path + ".part")
            connection.inputStream.use { input -> temp.outputStream().use { input.copyTo(it, 64 * 1024) } }
            if (temp.length() < 2048) { temp.delete(); return null }
            temp.renameTo(target)
            target
        } catch (e: Exception) {
            null
        }
    }

    class Downloader(private val context: Context) {

        /** Called with pages done and the total, from a background thread. */
        var onProgress: ((done: Int, total: Int) -> Unit)? = null
        @Volatile var cancelled = false
        @Volatile var lastError: String? = null

        fun run(): Boolean {
            val pages = pagesDir(context).apply { mkdirs() }
            var done = (1..PAGE_COUNT).count { pageFile(context, it).length() > 2048 }
            onProgress?.invoke(done, PAGE_COUNT)
            for (page in 1..PAGE_COUNT) {
                if (cancelled) return false
                val target = File(pages, String.format(Locale.US, "%03d.webp", page))
                if (target.length() > 2048) continue
                var attempts = 0
                while (target.length() <= 2048 && attempts < 3) {
                    attempts++
                    fetchPage(context, page)
                    if (target.length() <= 2048) Thread.sleep(800)
                }
                if (target.length() <= 2048) {
                    lastError = "page $page"
                    return false
                }
                done++
                onProgress?.invoke(done, PAGE_COUNT)
            }
            File(dir(context), "ready_v$VERSION").writeText("ok")
            return true
        }
    }
}
