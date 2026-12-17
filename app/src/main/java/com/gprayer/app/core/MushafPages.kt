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

    /** A page counts as there when it is big enough and really is a WebP image. */
    fun isPageOk(file: File): Boolean {
        if (file.length() <= 2048) return false
        return try {
            val head = ByteArray(12)
            java.io.FileInputStream(file).use { it.read(head) }
            String(head, Charsets.US_ASCII).contains("WEBP")
        } catch (e: Exception) {
            false
        }
    }

    /** The pages that are not on the device yet, so a restart never re-fetches the whole set. */
    fun missingPages(context: Context): List<Int> =
        (1..PAGE_COUNT).filter { !isPageOk(pageFile(context, it)) }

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
        if (isPageOk(target)) return target
        return try {
            val connection = (URL(pageUrl(page)).openConnection() as HttpURLConnection).apply {
                connectTimeout = 15000
                readTimeout = 20000
                instanceFollowRedirects = true
            }
            if (connection.responseCode != 200) {
                connection.disconnect()
                return null
            }
            val temp = File(target.path + ".part")
            try {
                connection.inputStream.use { input -> temp.outputStream().use { input.copyTo(it, 64 * 1024) } }
            } finally {
                connection.disconnect()
            }
            if (!isPageOk(temp)) {
                temp.delete()
                return null
            }
            if (!temp.renameTo(target)) {
                temp.delete()
                return null
            }
            target
        } catch (e: Exception) {
            File(target.path + ".part").delete()
            null
        }
    }

    class Downloader(private val context: Context) {

        /** Called from background threads: pages done, total, the retry number, and the page. */
        var onProgress: ((done: Int, total: Int, retrying: Int, page: Int) -> Unit)? = null
        @Volatile var cancelled = false
        @Volatile var lastError: String? = null

        /** Pages still absent, so a restart picks up where the last run stopped. */
        fun missing(): List<Int> = missingPages(context)

        fun run(): Boolean {
            pagesDir(context).mkdirs()
            val missing = missing()
            if (missing.isEmpty()) {
                File(dir(context), "ready_v$VERSION").writeText("ok")
                return true
            }
            val queue = MushafQueue(
                fetch = { page -> fetchPage(context, page) != null },
                cancelled = { cancelled }
            )
            val still = queue.run(missing) { done, total, retrying, page ->
                onProgress?.invoke(done, total, retrying, page)
            }
            return if (still.isEmpty() && !cancelled) {
                File(dir(context), "ready_v$VERSION").writeText("ok")
                true
            } else {
                lastError = if (still.isEmpty()) "cancelled" else "pages " + still.take(6).joinToString(",")
                false
            }
        }
    }
}
