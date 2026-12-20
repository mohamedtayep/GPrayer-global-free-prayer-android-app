package com.gprayer.app.core

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import java.io.File
import java.util.Locale

/**
 * SPEC: the user's decision (20 Dec) - the reader shows the printed mushaf's own pages, one image
 * per page, and the written page stands in only where an image is missing.
 *
 * The numbering is the reader's own: the same 604 pages the layout file and the page list use, so
 * page 100 here is page 100 everywhere. A page that is not on the phone is simply absent - nothing
 * here throws, waits or half-loads.
 */
object MushafPages {

    const val PAGE_COUNT = 604

    /** The width the pages are cut at, as `mushaf/manifest.json` names it. */
    const val WIDTH = 1240

    /** Three pages is the one on screen and the two the reader turns towards. */
    private const val KEEP = 3

    private val cache = object : LinkedHashMap<Int, Bitmap>(KEEP, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<Int, Bitmap>): Boolean =
            size > KEEP
    }

    fun dir(context: Context): File = File(context.filesDir, "mushaf/pages")

    fun file(context: Context, page: Int): File =
        File(dir(context), String.format(Locale.ROOT, "%03d.webp", page))

    fun available(context: Context, page: Int): Boolean {
        if (page !in 1..PAGE_COUNT) return false
        val f = file(context, page)
        return f.isFile && f.length() > 0L
    }

    /** How many pages are on the phone: the reader asks this once to choose its own page kind. */
    fun count(context: Context): Int {
        val files = dir(context).listFiles() ?: return 0
        var n = 0
        for (f in files) if (f.length() > 0L) n++
        return n
    }

    /** The page's bitmap, decoded once and kept for the pages around it. */
    @Synchronized
    fun bitmap(context: Context, page: Int): Bitmap? {
        cache[page]?.let { return it }
        if (!available(context, page)) return null
        val decoded = try {
            BitmapFactory.decodeFile(file(context, page).absolutePath)
        } catch (e: Exception) {
            null
        }
        if (decoded != null) cache[page] = decoded
        return decoded
    }

    /** The pack a page belongs to, when the manifest is there. */
    fun packOf(context: Context, page: Int): MushafPack? = MushafPacks.packOf(context, page)

    /** True when every page of the pack is on the phone. */
    fun complete(context: Context, pack: MushafPack): Boolean {
        if (pack.pageCount <= 0) return false
        for (page in pack.from..pack.to) if (!available(context, page)) return false
        return true
    }

    /** The packs the manifest names that are not on the phone yet, in order. */
    fun missing(context: Context): List<MushafPack> =
        MushafPacks.all(context).filter { !complete(context, it) }

    /** How much of the mushaf is on the phone, 0..100 by pages. */
    fun progress(context: Context): Int {
        val pages = count(context)
        return ((pages * 100) / PAGE_COUNT).coerceIn(0, 100)
    }

    /**
     * SPEC: the first pack ships inside the app, so the very first launch reads a real page with
     * no network at all. It is unpacked once, into the same folder the downloads land in.
     */
    fun unpackBundled(context: Context): Boolean {
        val packs = MushafPacks.bundled(context)
        var any = false
        for (pack in packs) {
            if (complete(context, pack)) {
                any = true
                continue
            }
            val name = "content/mushaf/" + String.format(Locale.ROOT, "mushaf-%03d.zip", pack.index)
            val unpacked = try {
                context.assets.open(name).use { unzip(context, it) }
            } catch (e: Exception) {
                false
            }
            if (unpacked) any = true
        }
        return any
    }

    /**
     * Downloads one pack and unpacks it. The bytes land in `<name>.part`, an interrupted download
     * resumes where it stopped, and nothing is unpacked until the bytes and the hash are the ones
     * the manifest names - so a half file can never become a page.
     *
     * Call this from a worker thread.
     */
    fun download(context: Context, pack: MushafPack, onBytes: (Long) -> Unit = {}): Boolean {
        if (pack.url.isBlank()) return false
        if (complete(context, pack)) return true
        val dir = packDir(context)
        if (!dir.isDirectory && !dir.mkdirs()) return false
        val part = File(dir, String.format(Locale.ROOT, "mushaf-%03d.zip.part", pack.index))
        val fetched = fetch(pack.url, part, onBytes) ||
            (pack.fallbackUrl.isNotBlank() && fetch(pack.fallbackUrl, part, onBytes))
        if (!fetched || !part.isFile) {
            return false
        }
        if (pack.bytes > 0 && part.length() != pack.bytes) {
            part.delete()
            return false
        }
        if (pack.sha256.isNotBlank() && !sha(part).equals(pack.sha256, ignoreCase = true)) {
            // A file that does not match the manifest is thrown away, never read.
            part.delete()
            return false
        }
        val unpacked = try {
            part.inputStream().use { unzip(context, it) }
        } catch (e: Exception) {
            false
        }
        if (unpacked) part.delete()
        return unpacked
    }

    /**
     * One HTTP fetch, resumed when the part file is already there. The server answers a Range
     * request with the rest of the file; a server that ignores it sends the whole file and the
     * part is written from the start.
     */
    private fun fetch(url: String, into: File, onBytes: (Long) -> Unit): Boolean {
        var connection: java.net.HttpURLConnection? = null
        return try {
            val already = if (into.isFile) into.length() else 0L
            connection = (java.net.URL(url).openConnection() as java.net.HttpURLConnection).apply {
                connectTimeout = 15000
                readTimeout = 20000
                instanceFollowRedirects = true
                setRequestProperty("Accept-Encoding", "identity")
                if (already > 0) setRequestProperty("Range", "bytes=$already-")
            }
            val code = connection.responseCode
            if (code !in 200..299) {
                if (code == 416) into.delete()
                return false
            }
            val append = already > 0 && code == 206
            var seen = if (append) already else 0L
            connection.inputStream.use { input ->
                java.io.FileOutputStream(into, append).use { out ->
                    val buffer = ByteArray(64 * 1024)
                    while (true) {
                        val read = input.read(buffer)
                        if (read <= 0) break
                        out.write(buffer, 0, read)
                        seen += read
                        onBytes(seen)
                    }
                }
            }
            true
        } catch (e: Exception) {
            false
        } finally {
            connection?.disconnect()
        }
    }

    /** Unpacks the page images of one pack; only names that are a page number are taken. */
    private fun unzip(context: Context, input: java.io.InputStream): Boolean {
        val pages = dir(context)
        if (!pages.isDirectory && !pages.mkdirs()) return false
        var written = 0
        java.util.zip.ZipInputStream(java.io.BufferedInputStream(input)).use { zip ->
            while (true) {
                val entry = zip.nextEntry ?: break
                val name = entry.name.substringAfterLast('/')
                val page = if (name.length == 7 && name.endsWith(".webp")) {
                    name.substring(0, 3).toIntOrNull()
                } else {
                    null
                }
                if (page != null && page in 1..PAGE_COUNT && !entry.isDirectory) {
                    val target = file(context, page)
                    val temp = File(pages, String.format(Locale.ROOT, "%03d.webp.part", page))
                    temp.outputStream().use { out -> zip.copyTo(out, 64 * 1024) }
                    if (temp.length() > 0L && temp.renameTo(target)) {
                        written++
                    } else {
                        temp.delete()
                    }
                }
                zip.closeEntry()
            }
        }
        return written > 0
    }

    private fun sha(file: File): String = try {
        val digest = java.security.MessageDigest.getInstance("SHA-256")
        file.inputStream().use { input ->
            val buffer = ByteArray(64 * 1024)
            while (true) {
                val read = input.read(buffer)
                if (read <= 0) break
                digest.update(buffer, 0, read)
            }
        }
        digest.digest().joinToString("") { "%02x".format(it.toInt() and 0xFF) }
    } catch (e: Exception) {
        ""
    }

    /** Where the packs are kept while they are being fetched and unpacked. */
    fun packDir(context: Context): File =
        File(context.filesDir, "mushaf/packs").apply { if (!isDirectory) mkdirs() }

    @Synchronized
    fun clear() = cache.clear()
}
