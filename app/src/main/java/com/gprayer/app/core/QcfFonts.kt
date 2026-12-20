package com.gprayer.app.core

import android.content.Context
import android.graphics.Typeface
import android.util.LruCache
import org.json.JSONObject
import java.io.File
import java.util.zip.ZipFile

/**
 * SPEC: the user's decision (20 Dec) - the mushaf is drawn with the QCF V2 page fonts: every page
 * has its own font, and every word on it is one glyph of that font. The fonts travel as ten zips
 * of sixty pages each (the last carries the four extra pages), fetched once, checked against the
 * size and the hash the manifest names, and unpacked page by page into the cache as the reader
 * reaches them.
 *
 * Nothing here touches the screen and nothing here is drawn: this is the store only. A page whose
 * font is not on the phone reads [isReady] false, and the reader must show the Unicode layer
 * rather than set the page in any other font.
 */
data class QcfPage(val page: Int, val file: String, val bytes: Long)

data class QcfPack(
    val id: String,
    val firstPage: Int,
    val lastPage: Int,
    val url: String,
    val bytes: Long,
    val sha256: String,
    val pages: List<QcfPage>
)

object QcfFonts {

    private const val MANIFEST = "qcf_fonts.json"
    private const val CACHE_KEEP = 8

    /** Where a render reads its page fonts from, when it has no network. Never set in a release. */
    private const val LOCAL_DIR_PROPERTY = "qcf.font.dir"

    private var cache: List<QcfPack>? = null
    private val fonts = LruCache<String, Typeface>(6)

    /** Every pack the manifest knows about, in page order. */
    fun packs(context: Context): List<QcfPack> {
        cache?.let { return it }
        val out = ArrayList<QcfPack>()
        try {
            val root = JSONObject(Assets.text(context, MANIFEST))
            val items = root.optJSONArray("packs") ?: return emptyList()
            for (i in 0 until items.length()) {
                val item = items.optJSONObject(i) ?: continue
                val id = item.optString("id")
                if (id.isBlank()) continue
                val pages = ArrayList<QcfPage>()
                val list = item.optJSONArray("pages")
                if (list != null) {
                    for (j in 0 until list.length()) {
                        val page = list.optJSONObject(j) ?: continue
                        val number = page.optInt("page", 0)
                        if (number in 1..604) {
                            pages.add(
                                QcfPage(
                                    page = number,
                                    file = page.optString("file"),
                                    bytes = page.optLong("bytes", 0L)
                                )
                            )
                        }
                    }
                }
                out.add(
                    QcfPack(
                        id = id,
                        firstPage = item.optInt("firstPage", 0),
                        lastPage = item.optInt("lastPage", 0),
                        url = item.optString("url"),
                        bytes = item.optLong("bytes", 0L),
                        sha256 = item.optString("sha256"),
                        pages = pages
                    )
                )
            }
        } catch (e: Exception) {
            return emptyList()
        }
        cache = out
        return out
    }

    fun packOf(context: Context, page: Int): QcfPack? =
        packs(context).firstOrNull { page >= it.firstPage && page <= it.lastPage }

    fun page(context: Context, page: Int): QcfPage? =
        packOf(context, page)?.pages?.firstOrNull { it.page == page }

    fun dir(context: Context): File =
        File(context.filesDir, "qcf").apply { if (!isDirectory) mkdirs() }

    /** The pack's zip, as it sits on the phone. */
    fun zip(context: Context, pack: QcfPack): File = File(dir(context), pack.id + ".zip")

    /** The unpacked page, in the cache, once it has been read out of the zip. */
    fun pageFile(context: Context, page: Int): File =
        File(File(context.cacheDir, "qcf").apply { if (!isDirectory) mkdirs() },
            (page(context, page)?.file ?: "p" + page + ".ttf"))

    /**
     * True only when the pack is on the phone and its bytes are still the ones the manifest
     * names. A pack with no declared size can never be trusted, so it is never reported ready.
     */
    fun isDownloaded(context: Context, pack: QcfPack): Boolean {
        val file = zip(context, pack)
        if (!file.isFile || file.length() == 0L) return false
        if (pack.bytes <= 0L || file.length() != pack.bytes) return false
        return pack.sha256.isBlank() || ContentPacks.sha256(file).equals(pack.sha256, ignoreCase = true)
    }

    /**
     * Fetches one pack, and picks up where it stopped if an earlier attempt was cut short: the
     * bytes live in `<id>.zip.part`, the request asks for the rest of the file, and a server that
     * ignores the range starts the pack again instead of gluing two different files together.
     *
     * Call this from a worker thread. The pack only becomes readable after its size and its hash
     * match, so a half-written or altered download is never drawn.
     */
    fun download(context: Context, pack: QcfPack, onProgress: (Int) -> Unit = {}): Boolean {
        if (pack.url.isBlank() || pack.bytes <= 0L) return false
        val part = File(dir(context), pack.id + ".zip.part")
        try {
            var have = if (part.isFile) part.length() else 0L
            if (have > pack.bytes) {
                part.delete()
                have = 0L
            }
            if (have < pack.bytes) {
                val connection = try {
                    (java.net.URL(pack.url).openConnection() as java.net.HttpURLConnection).apply {
                        connectTimeout = 15000
                        readTimeout = 30000
                        instanceFollowRedirects = true
                        setRequestProperty("Accept-Encoding", "identity")
                        if (have > 0L) setRequestProperty("Range", "bytes=" + have + "-")
                    }
                } catch (e: Exception) {
                    return false
                }
                try {
                    val code = connection.responseCode
                    val appending = have > 0L && code == 206
                    if (code !in 200..299) return false
                    if (have > 0L && !appending) {
                        // The server sent the whole file: the earlier bytes are of no use.
                        part.delete()
                        have = 0L
                    }
                    var seen = have
                    var lastPct = -1
                    connection.inputStream.use { input ->
                        part.appendBytes(input, { read ->
                            seen += read
                            val pct = ((seen * 100) / pack.bytes).toInt().coerceIn(0, 100)
                            if (pct != lastPct) {
                                lastPct = pct
                                onProgress(pct)
                            }
                        })
                    }
                } finally {
                    connection.disconnect()
                }
            }
            if (!part.isFile || part.length() != pack.bytes) return false
            if (pack.sha256.isNotBlank() &&
                !ContentPacks.sha256(part).equals(pack.sha256, ignoreCase = true)
            ) {
                // The bytes are the wrong ones: keeping them would only resume a broken pack.
                part.delete()
                return false
            }
            val target = zip(context, pack)
            target.delete()
            if (!part.renameTo(target)) return false
            onProgress(100)
            return true
        } catch (e: Exception) {
            return false
        }
    }

    private inline fun File.appendBytes(
        input: java.io.InputStream,
        onRead: (Int) -> Unit
    ) {
        // Append, never truncate: a resumed pack keeps the bytes the last attempt left behind.
        java.io.FileOutputStream(this, true).use { out ->
            val buffer = ByteArray(64 * 1024)
            while (true) {
                val read = input.read(buffer)
                if (read <= 0) break
                out.write(buffer, 0, read)
                onRead(read)
            }
        }
    }

    /**
     * Takes one page's font out of its pack and leaves it in the cache. Null when the pack is not
     * on the phone, is not the pack the manifest named, or does not carry that page.
     */
    fun extract(context: Context, pack: QcfPack, page: Int): File? {
        if (!isDownloaded(context, pack)) return null
        val entry = pack.pages.firstOrNull { it.page == page } ?: return null
        if (entry.file.isBlank()) return null
        val target = pageFile(context, page)
        // The page directory is made here, not assumed: a phone that cleared its cache has no
        // qcf folder, and the unpack used to fail silently and leave the page on the Unicode layer.
        target.parentFile?.mkdirs()
        if (target.isFile && target.length() > 0L) return target
        return try {
            ZipFile(zip(context, pack)).use { archive ->
                val source = archive.getEntry(entry.file) ?: return null
                val temp = File(target.parentFile, target.name + ".part")
                archive.getInputStream(source).use { input ->
                    temp.outputStream().use { out ->
                        input.copyTo(out, 64 * 1024)
                    }
                }
                if (temp.length() == 0L) {
                    temp.delete()
                    return null
                }
                if (entry.bytes > 0L && temp.length() != entry.bytes) {
                    temp.delete()
                    return null
                }
                target.delete()
                if (!temp.renameTo(target)) {
                    temp.delete()
                    return null
                }
                target.setLastModified(System.currentTimeMillis())
                target
            }
        } catch (e: Exception) {
            null
        }
    }

    /**
     * The page's own font, or null. A null here is the reader's signal to show the Unicode layer:
     * a page is never set in a font that is not the one it was printed with.
     */
    /**
     * Where a page's Typeface comes from. A seam on purpose: the test that proves page 562 ends as
     * a font can watch the file arrive here even on a JVM that cannot build a real Typeface.
     */
    internal var loader: (File) -> Typeface? = { file -> realLoader(file) }

    /** The real font layer: the file on disk turned into a Typeface, or null when it cannot be. */
    internal fun realLoader(file: File): Typeface? {
        try {
            Typeface.createFromFile(file)?.let { return it }
        } catch (e: Exception) {
        }
        return try {
            Typeface.createFromFile(file.absolutePath)
        } catch (e: Exception) {
            null
        }
    }

    fun font(context: Context, page: Int): Typeface? {
        fonts.get(page.toString())?.let { return it }
        // A local directory of page fonts, for a render or a test that has no network: nothing is
        // bundled in the APK, and the release build never sets this.
        localFont(page)?.let { file ->
            val typeface = loader(file)
            if (typeface != null) {
                fonts.put(page.toString(), typeface)
                return typeface
            }
        }
        val pack = packOf(context, page) ?: return null
        val file = pageFile(context, page).takeIf { it.isFile && it.length() > 0L }
            ?: extract(context, pack, page)
            ?: return null
        val typeface = loader(file) ?: return null
        fonts.put(page.toString(), typeface)
        return typeface
    }

    fun isReady(context: Context, page: Int): Boolean =
        localFont(page) != null || packOf(context, page)?.let { isDownloaded(context, it) } == true

    /** The page's font in the local directory a render or a test points us at, when there is one. */
    private fun localFont(page: Int): File? {
        val dir = System.getProperty(LOCAL_DIR_PROPERTY)?.takeIf { it.isNotBlank() } ?: return null
        val file = File(dir, "p" + page.toString().padStart(3, '0') + ".ttf")
        return file.takeIf { it.isFile && it.length() > 0L }
    }

    /**
     * Unpacks the pages around the one on screen - five of them - so a page turn never waits for
     * a zip to be read, and drops the oldest files so the cache cannot grow without end.
     *
     * Call this from a worker thread; it does nothing on the thread that draws.
     */
    fun prefetchAround(context: Context, page: Int, radius: Int = 2) {
        val pack = packOf(context, page) ?: return
        prefetchAround(context, pack, page, radius)
    }

    /** The same, for a pack the caller already resolved. */
    fun prefetchAround(context: Context, pack: QcfPack, page: Int, radius: Int = 2) {
        if (!isDownloaded(context, pack)) return
        val first = (page - radius).coerceAtLeast(pack.firstPage)
        val last = (page + radius).coerceAtMost(pack.lastPage)
        for (number in first..last) {
            if (number == page) continue
            extract(context, pack, number)
        }
        extract(context, pack, page)
        trim(context)
    }

    /** Keeps the newest [CACHE_KEEP] unpacked pages and deletes the rest. */
    fun trim(context: Context) {
        val dir = File(context.cacheDir, "qcf")
        val files = dir.listFiles()?.filter { it.isFile && it.name.endsWith(".ttf") } ?: return
        if (files.size <= CACHE_KEEP) return
        files.sortedBy { it.lastModified() }
            .take(files.size - CACHE_KEEP)
            .forEach { it.delete() }
    }

    /** How many of the ten packs are on the phone, for the screen that shows the download. */
    fun downloadedCount(context: Context): Int = packs(context).count { isDownloaded(context, it) }

    fun forget() {
        cache = null
        fonts.evictAll()
    }
}
