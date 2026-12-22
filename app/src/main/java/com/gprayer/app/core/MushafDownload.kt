package com.gprayer.app.core

import android.content.Context
import java.io.File
import java.io.FileOutputStream
import java.net.HttpURLConnection
import java.net.URL
import java.security.MessageDigest
import java.util.zip.ZipInputStream

/**
 * The 604 printed pages, fetched once.
 *
 * SPEC (محمد): «نسخة واحدة بس — التجويد الملوّن … تنزيل واحد مرة واحدة (مش حزم)» و«استكمال لو
 * انقطع». One archive, resumed with an HTTP range, checked against its own SHA-256 and then
 * against a SHA-256 for every page before a single one is kept.
 */
object MushafDownload {

    const val PAGE_COUNT = 604

    private const val URL_BASE =
        "https://github.com/mohamedtayep/GPrayer-global-free-prayer-android-app/releases/download/mushaf-v1/mushaf-tajweed-v1.zip"

    /** The archive as it was published: 604 pages at 960px, WebP q65. */
    const val BYTES = 87_452_436L
    const val SHA256 = "d118f9296976eb33034a585e1d46a7f74601867efb7a633b3b9ba30e04992552"

    fun archive(context: Context): File = File(context.filesDir, "mushaf-pack.zip")

    private fun marker(context: Context): File = File(context.filesDir, "mushaf-pages/.verified")

    fun isReady(context: Context): Boolean = marker(context).exists()

    fun downloadedBytes(context: Context): Long = archive(context).let { if (it.exists()) it.length() else 0L }

    fun progress(context: Context): Int =
        (downloadedBytes(context) * 100 / BYTES).toInt().coerceIn(0, 100)

    /**
     * Fetches the archive, continuing from whatever is already on disk, then verifies and
     * unpacks it. [onProgress] gets 0..100 of the download and then of the check.
     */
    fun fetch(context: Context, onProgress: (Int, String) -> Unit): Boolean {
        val file = archive(context)
        var have = if (file.exists()) file.length() else 0L
        if (have < BYTES) {
            if (!download(file, have) { pct -> onProgress(pct, "download") }) return false
        }
        if (file.length() != BYTES || sha256(file) != SHA256) {
            file.delete()
            return false
        }
        onProgress(100, "check")
        return unpack(context, file)
    }

    private fun download(file: File, from: Long, onProgress: (Int) -> Unit): Boolean {
        var start = from
        val conn = (URL(URL_BASE).openConnection() as HttpURLConnection).apply {
            connectTimeout = 20_000
            readTimeout = 30_000
            if (start > 0) setRequestProperty("Range", "bytes=$start-")
        }
        try {
            conn.connect()
            val code = conn.responseCode
            if (code == 416) {
                // nothing left to send: the file is already whole
                return file.length() == BYTES
            }
            if (code != 200 && code != 206) return false
            if (code == 200) start = 0 // the server ignored the range: start over
            val append = start > 0
            FileOutputStream(file, append).use { out ->
                conn.inputStream.use { input ->
                    val buffer = ByteArray(64 * 1024)
                    var written = start
                    while (true) {
                        val read = input.read(buffer)
                        if (read <= 0) break
                        out.write(buffer, 0, read)
                        written += read
                        onProgress((written * 100 / BYTES).toInt().coerceIn(0, 100))
                    }
                }
            }
            return true
        } catch (e: Exception) {
            return false
        } finally {
            conn.disconnect()
        }
    }

    /** Checks every page's SHA-256 as it comes out of the archive, then drops the archive. */
    private fun unpack(context: Context, file: File): Boolean {
        val wanted = readManifest(context) ?: return false
        val dir = MushafImages.dir(context)
        dir.mkdirs()
        var kept = 0
        ZipInputStream(file.inputStream().buffered()).use { zip ->
            while (true) {
                val entry = zip.nextEntry ?: break
                val name = entry.name.substringAfterLast('/')
                val expect = wanted[name] ?: continue
                val target = File(dir, name)
                val tmp = File(dir, name + ".part")
                FileOutputStream(tmp).use { out -> zip.copyTo(out) }
                if (sha256(tmp) != expect) {
                    tmp.delete()
                    return false
                }
                if (target.exists()) target.delete()
                if (!tmp.renameTo(target)) return false
                kept++
            }
        }
        if (kept < PAGE_COUNT) return false
        file.delete()
        marker(context).apply { parentFile?.mkdirs() }.writeText(SHA256)
        return true
    }

    private fun readManifest(context: Context): Map<String, String>? = try {
        context.assets.open("mushaf/pages.sha256").bufferedReader().useLines { lines ->
            lines.mapNotNull { line ->
                val parts = line.trim().split(" ")
                if (parts.size == 2) parts[0] to parts[1] else null
            }.toMap()
        }
    } catch (e: Exception) {
        null
    }

    fun sha256(file: File): String {
        val digest = MessageDigest.getInstance("SHA-256")
        file.inputStream().buffered().use { input ->
            val buffer = ByteArray(64 * 1024)
            while (true) {
                val read = input.read(buffer)
                if (read <= 0) break
                digest.update(buffer, 0, read)
            }
        }
        return digest.digest().joinToString("") { "%02x".format(it) }
    }
}
