package com.gprayer.app.core

import android.content.Context
import android.os.Handler
import android.os.Looper
import java.io.File
import java.net.HttpURLConnection
import java.net.URL
import java.util.Collections
import java.util.Locale
import java.util.zip.ZipInputStream

/**
 * The printed pages of the Madinah mushaf, 604 of them.
 *
 * The first pack ships inside the app, so the Quran opens on a real page with no network at
 * all. Every other page is fetched once, from this project's own release, ten pages at a time,
 * and stays on the device from then on. A page that is not there yet is drawn by the reader's
 * own text page, and the printed page replaces it as soon as the pack lands.
 */
object MushafPages {

    const val COUNT = 604

    /** Pages per pack in the `mushaf-pages` release, and how many packs that release carries. */
    private const val PER_PACK = 10
    private const val PACKS = 60

    private const val URL_TEMPLATE =
        "https://github.com/mohamedtayep/GPrayer-global-free-prayer-android-app/releases/download/mushaf-pages/mushaf-%03d.zip"

    /** Packs being fetched right now, so a swipe across ten pages does not fetch ten times. */
    private val running = Collections.synchronizedSet(HashSet<Int>())

    private fun dir(context: Context): File = File(context.filesDir, "mushaf").apply { mkdirs() }

    private fun name(page: Int): String = String.format(Locale.US, "%03d.webp", page)

    /**
     * The page on the device, or null when it has never been fetched. A bundled page is copied
     * out of the APK once, so the reader has one code path for both.
     */
    fun existing(context: Context, page: Int): File? {
        if (page < 1 || page > COUNT) return null
        val file = File(dir(context), name(page))
        if (file.exists() && file.length() > 0) return file
        return try {
            context.assets.open("mushaf/" + name(page)).use { input ->
                file.outputStream().use { out -> input.copyTo(out) }
            }
            if (file.length() > 0) file else null
        } catch (e: Exception) {
            null
        }
    }

    fun packOf(page: Int): Int = ((page - 1) / PER_PACK + 1).coerceIn(1, PACKS)

    /**
     * Fetches the pack that holds [page], saves every page in it, and calls [onReady] on the main
     * thread once the page is really there. A refused or failed download simply leaves the
     * caller on the written page; nothing is thrown at the reader.
     */
    fun ensure(context: Context, page: Int, onReady: () -> Unit) {
        if (page < 1 || page > COUNT) return
        if (existing(context, page) != null) {
            onReady()
            return
        }
        val first = packOf(page)
        if (!running.add(first)) return
        val app = context.applicationContext
        Thread {
            // The packs do not divide 604 exactly, so a page can sit in the pack either side of
            // the one the arithmetic names: pack 60 carries 595..604. The neighbours are tried
            // before giving up, which is what left the last pages of the mushaf unreachable.
            val candidates = listOf(first, first + 1, first - 1).filter { it in 1..PACKS }
            var ready = false
            try {
                for (pack in candidates) {
                    if (download(app, pack, page)) {
                        ready = true
                        break
                    }
                }
            } catch (e: Exception) {
                ready = false
            } finally {
                running.remove(first)
            }
            if (ready) Handler(Looper.getMainLooper()).post { onReady() }
        }.apply { isDaemon = true }.start()
    }

    /** Fetches one pack and keeps every page in it. True when [page] really arrived. */
    private fun download(context: Context, pack: Int, page: Int): Boolean = try {
        val connection = URL(String.format(Locale.US, URL_TEMPLATE, pack))
            .openConnection() as HttpURLConnection
        connection.connectTimeout = 15000
        connection.readTimeout = 40000
        connection.instanceFollowRedirects = true
        connection.inputStream.use { stream ->
            ZipInputStream(stream).use { zip ->
                while (true) {
                    val entry = zip.nextEntry ?: break
                    val fileName = entry.name.substringAfterLast('/')
                    if (!fileName.endsWith(".webp")) continue
                    val target = File(dir(context), fileName)
                    if (target.exists() && target.length() > 0) continue
                    val temp = File(dir(context), fileName + ".part")
                    temp.outputStream().use { out -> zip.copyTo(out) }
                    if (temp.length() > 0) temp.renameTo(target) else temp.delete()
                }
            }
        }
        existing(context, page) != null
    } catch (e: Exception) {
        false
    }
}
