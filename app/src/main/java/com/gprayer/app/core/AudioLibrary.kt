package com.gprayer.app.core

import android.content.Context
import java.io.File

/**
 * SPEC: one door to the recitation files.
 *
 * The player, the download screen and the listening tab all ask this object the same questions,
 * so there is one answer about what is on the device: which surahs are whole, how much space they
 * take, what a reader still needs, and how a download runs and stops. Nothing else in the app
 * opens a recitation file or starts a download.
 */
object AudioLibrary {

    /** What one reader looks like from here: their name, and how much of the mushaf is here. */
    data class State(
        val code: String,
        val name: String,
        val downloaded: Int,
        val total: Int,
        val bytes: Long
    ) {
        val complete: Boolean get() = downloaded >= total
    }

    /** Downloads are started and stopped through this, so a screen can leave and come back. */
    @Volatile private var cancelFlag = false

    fun reader(context: Context, code: String): QuranAudio.Reciter? =
        QuranAudio.reciters(context).firstOrNull { it.code == code }

    fun state(context: Context, code: String): State {
        val reciter = reader(context, code)
        val total = reciter?.surahCount?.takeIf { it > 0 } ?: QuranMeta.SURAH_COUNT
        var done = 0
        var bytes = 0L
        for (surah in 1..QuranMeta.SURAH_COUNT) {
            val file = QuranAudio.surahFile(context, code, surah)
            if (QuranAudio.isDownloaded(context, code, surah)) {
                done++
                bytes += file.length()
            }
        }
        return State(
            code = code,
            name = reciter?.arabic?.takeIf { it.isNotBlank() } ?: code,
            downloaded = done,
            total = total.coerceAtMost(QuranMeta.SURAH_COUNT),
            bytes = bytes
        )
    }

    /** The files this reader has on the device, by surah number. */
    fun downloaded(context: Context, code: String): List<Int> =
        (1..QuranMeta.SURAH_COUNT).filter { QuranAudio.isDownloaded(context, code, it) }

    /** True when the surah can be played from the device. */
    fun isReady(context: Context, code: String, surah: Int): Boolean =
        QuranAudio.isDownloaded(context, code, surah)

    fun file(context: Context, code: String, surah: Int): File = QuranAudio.surahFile(context, code, surah)

    /** How long the file on the device really is, in milliseconds; 0 when it cannot be read. */
    fun durationMs(context: Context, code: String, surah: Int): Long {
        val f = file(context, code, surah)
        if (!f.exists()) return 0L
        return try {
            val retriever = android.media.MediaMetadataRetriever()
            try {
                retriever.setDataSource(f.absolutePath)
                retriever.extractMetadata(android.media.MediaMetadataRetriever.METADATA_KEY_DURATION)
                    ?.toLongOrNull() ?: 0L
            } finally {
                retriever.release()
            }
        } catch (e: Exception) {
            0L
        }
    }

    /** One surah through the same door as the rest: same checks, same failure reasons. */
    fun downloadSurah(context: Context, code: String, surah: Int): Boolean =
        QuranAudio.downloadResult(context, code, surah).ok

    fun cancel() {
        cancelFlag = true
    }

    fun resetCancel() {
        cancelFlag = false
    }

    /**
     * Downloads every surah this reader is missing, in order, reporting after each one.
     * [onProgress] runs on the calling thread: a caller that touches views must post it back.
     * Returns how many surahs are on the device when it ends, cancelled or not.
     */
    /** What a full download ended with: how many surahs are here, and why any of them is not. */
    data class Summary(val done: Int, val total: Int, val failed: Int, val reason: String)

    fun downloadAll(
        context: Context,
        code: String,
        onProgress: (done: Int, total: Int) -> Unit = { _, _ -> }
    ): Summary {
        resetCancel()
        val total = QuranMeta.SURAH_COUNT
        var done = 0
        var failed = 0
        var reason = ""
        for (surah in 1..total) {
            if (cancelFlag) break
            if (!QuranAudio.isDownloaded(context, code, surah)) {
                val result = QuranAudio.downloadResult(context, code, surah)
                if (!result.ok) {
                    failed++
                    if (reason.isEmpty()) {
                        reason = result.failure?.name?.lowercase().orEmpty() + " " + result.detail
                    }
                }
            }
            if (QuranAudio.isDownloaded(context, code, surah)) done++
            onProgress(done, total)
        }
        return Summary(done, total, failed, reason)
    }

    /** Downloads the surahs a juz touches, for a reader who does not want the whole book. */
    fun downloadJuz(
        context: Context,
        code: String,
        juz: Int,
        onProgress: (done: Int, total: Int) -> Unit = { _, _ -> }
    ): Summary {
        resetCancel()
        val from = QuranRepository.juzStart(juz).first
        val to = if (juz >= QuranMeta.JUZ_COUNT) QuranMeta.SURAH_COUNT
        else (QuranRepository.juzStart(juz + 1).first).coerceAtLeast(from)
        val surahs = (from..to.coerceAtMost(QuranMeta.SURAH_COUNT)).toList()
        var done = 0
        var failed = 0
        var reason = ""
        for (surah in surahs) {
            if (cancelFlag) break
            if (!QuranAudio.isDownloaded(context, code, surah)) {
                val result = QuranAudio.downloadResult(context, code, surah)
                if (!result.ok) {
                    failed++
                    if (reason.isEmpty()) reason = result.failure?.name?.lowercase().orEmpty() + " " + result.detail
                }
            }
            if (QuranAudio.isDownloaded(context, code, surah)) done++
            onProgress(done, surahs.size)
        }
        return Summary(done, surahs.size, failed, reason)
    }

    /** Rough size of what is still missing, from the average of what is already here. */
    fun estimatedMissingBytes(context: Context, code: String): Long {
        val state = state(context, code)
        val missing = (state.total - state.downloaded).coerceAtLeast(0)
        if (missing == 0) return 0
        // The real files average about 12 MB a surah (Al-Baqarah alone is 115 MB); 60 MB was
        // five times the truth and made the warning frightening.
        val average = if (state.downloaded > 0) state.bytes / state.downloaded else 12L * 1024 * 1024
        return average * missing
    }

    /** Free space on the device, in bytes. */
    fun freeBytes(context: Context): Long {
        val dir = QuranAudio.dir(context, "probe")
        return try {
            dir.usableSpace
        } catch (e: Exception) {
            -1
        }
    }

    /** Removes this reader's files. Returns how many bytes were freed. */
    fun deleteAll(context: Context, code: String): Long {
        var freed = 0L
        for (surah in 1..QuranMeta.SURAH_COUNT) {
            val file = QuranAudio.surahFile(context, code, surah)
            if (file.exists()) {
                freed += file.length()
                file.delete()
            }
        }
        return freed
    }

    /** "٤٥٠ م.ب" / "450 MB" — the size the screen shows before and after a download. */
    fun sizeLabel(context: Context, bytes: Long): String {
        val mb = bytes / (1024.0 * 1024.0)
        val text = if (mb >= 1) String.format(java.util.Locale.ROOT, "%.1f", mb)
        else String.format(java.util.Locale.ROOT, "%.0f", bytes / 1024.0)
        return Digits.of(text) + " " + context.getString(if (mb >= 1) com.gprayer.app.R.string.unit_mb else com.gprayer.app.R.string.unit_kb)
    }
}
