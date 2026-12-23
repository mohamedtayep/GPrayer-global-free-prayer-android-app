package com.gprayer.app.core

import android.content.Context
import java.io.File
import java.net.HttpURLConnection
import java.net.URL

/**
 * The 604 printed pages, fetched once from the source that prints them.
 *
 * SPEC (محمد): «القرار: (أ) — نكمّل على صور Sakina زي ما هي» و«تنزيل واحد مرة واحدة (مش حزم)»
 * و«تحقق sha256 لكل صفحة». So each page is taken from SakinaDevGroup/mushaf-tajweed-cdn exactly
 * as it is served - the light file and the dark file - checked against its own published
 * SHA-256 before it is kept, and a page already on the device is never fetched again. A page
 * that fails its check is dropped and tried on the mirror host.
 */
object MushafDownload {

    const val PAGE_COUNT = MushafImages.PAGE_COUNT

    /** Both readings, so the night page is the source's own file and not a filter. */
    private val THEMES = listOf(false, true)

    fun isReady(context: Context): Boolean =
        (1..PAGE_COUNT).all { MushafImages.isDownloaded(context, it, false) }

    fun progress(context: Context): Int {
        val have = (1..PAGE_COUNT).count { MushafImages.isDownloaded(context, it, false) }
        return (have * 100 / PAGE_COUNT).coerceIn(0, 100)
    }

    fun downloadedBytes(context: Context): Long = MushafImages.totalBytes(context)

    /**
     * Walks the pages, taking only what is missing. [onProgress] gets 0..100 and the phase.
     * Returns true when every page is on the device and verified.
     */
    fun fetch(context: Context, onProgress: (Int, String) -> Unit): Boolean {
        for (page in 1..PAGE_COUNT) {
            for (night in THEMES) {
                if (MushafImages.isDownloaded(context, page, night)) continue
                if (!fetchOne(context, page, night)) return false
            }
            onProgress(page * 100 / PAGE_COUNT, "download")
        }
        onProgress(100, "check")
        return isReady(context)
    }

    private fun fetchOne(context: Context, page: Int, night: Boolean): Boolean {
        for (url in MushafImages.urls(page, night)) {
            val bytes = read(url) ?: continue
            val saved = MushafImages.save(context, page, bytes, night)
            if (saved != null) return true
            // the digest did not match: try the mirror, then give up on this page
        }
        return false
    }

    private fun read(url: String): ByteArray? {
        val conn = (URL(url).openConnection() as HttpURLConnection).apply {
            connectTimeout = 20_000
            readTimeout = 30_000
        }
        return try {
            conn.connect()
            if (conn.responseCode != 200) return null
            conn.inputStream.use { it.readBytes() }
        } catch (e: Exception) {
            null
        } finally {
            conn.disconnect()
        }
    }
}
