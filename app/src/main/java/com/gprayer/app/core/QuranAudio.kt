package com.gprayer.app.core

import android.content.Context
import java.io.File
import java.io.FileOutputStream
import java.net.HttpURLConnection
import java.net.URL

/**
 * Recitation, one file per ayah, from the AlQuran Cloud CDN (cdn.islamic.network).
 *
 * One file per ayah is what makes the sync exact instead of estimated: while ayah N
 * plays, ayah N is the one highlighted, and the next file starts when it ends.
 */
object QuranAudio {

    data class Reciter(val id: String, val arabic: String, val english: String)

    /** Bitrate of the files we fetch and keep on the device. */
    const val BITRATE = 64

    val reciters = listOf(
        Reciter("ar.alafasy", "مشاري العفاسي", "Mishary Alafasy"),
        Reciter("ar.abdulbasitmurattal", "عبد الباسط (مرتل)", "Abdul Basit (Murattal)"),
        Reciter("ar.husary", "محمود خليل الحصري", "Al-Husary"),
        Reciter("ar.minshawi", "محمد صديق المنشاوي", "Al-Minshawi"),
        Reciter("ar.abdurrahmaansudais", "عبد الرحمن السديس", "As-Sudais"),
        Reciter("ar.shaatree", "أبو بكر الشاطري", "Ash-Shaatree"),
        Reciter("ar.ahmedajamy", "أحمد بن علي العجمي", "Al-Ajamy"),
        Reciter("ar.hudhaify", "علي الحذيفي", "Al-Hudhaify")
    )

    fun reciter(id: String): Reciter = reciters.firstOrNull { it.id == id } ?: reciters[0]

    /** The ayah's number across the whole mushaf, which is how the files are named. */
    fun globalAyah(surah: Int, ayah: Int): Int {
        var n = 0
        for (s in 1 until surah.coerceIn(1, QuranMeta.SURAH_COUNT)) n += QuranMeta.ayahCounts[s - 1]
        return n + ayah.coerceAtLeast(1)
    }

    /**
     * The one place the recitation source lives. Track C is checking the licence of this
     * CDN; if it has to change, only this base moves. Nothing else in the app knows the host.
     *
     * Pattern: <base>/<bitrate>/<reciterId>/<globalAyah>.mp3
     */
    const val SOURCE_BASE = "https://cdn.islamic.network/quran/audio"

    /** False when the source's licence does not allow shipping recitation in 1.0. */
    var enabled: Boolean = true

    fun url(reciterId: String, surah: Int, ayah: Int): String =
        "$SOURCE_BASE/$BITRATE/$reciterId/${globalAyah(surah, ayah)}.mp3"

    fun dir(context: Context, reciterId: String): File =
        File(context.filesDir, "quran-audio/$reciterId").apply { mkdirs() }

    fun file(context: Context, reciterId: String, surah: Int, ayah: Int): File =
        File(dir(context, reciterId), "${globalAyah(surah, ayah)}.mp3")

    fun isDownloaded(context: Context, reciterId: String, surah: Int, ayah: Int): Boolean =
        file(context, reciterId, surah, ayah).let { it.exists() && it.length() > 1024 }

    fun downloadedCount(context: Context, reciterId: String, surah: Int): Int {
        val total = QuranMeta.ayahCounts[surah.coerceIn(1, QuranMeta.SURAH_COUNT) - 1]
        var done = 0
        for (a in 1..total) if (isDownloaded(context, reciterId, surah, a)) done++
        return done
    }

    /** Rough size of a whole surah at [BITRATE]: an average ayah is about 125 KB. */
    fun surahSizeMb(surah: Int): Int {
        val ayahs = QuranMeta.ayahCounts[surah.coerceIn(1, QuranMeta.SURAH_COUNT) - 1]
        return ((ayahs * 128) / 1024).coerceAtLeast(1)
    }

    @Volatile
    private var cancelled = false

    @Volatile
    var downloadingSurah: Int = 0
        private set

    fun cancel() {
        cancelled = true
    }

    /**
     * Downloads one surah, ayah by ayah, skipping what is already on the device.
     * Runs on a worker thread and reports progress on it; the caller posts to the UI.
     */
    fun downloadSurah(
        context: Context,
        reciterId: String,
        surah: Int,
        onProgress: (done: Int, total: Int) -> Unit,
        onDone: (Boolean) -> Unit
    ) {
        cancelled = false
        downloadingSurah = surah
        Thread {
            val total = QuranMeta.ayahCounts[surah.coerceIn(1, QuranMeta.SURAH_COUNT) - 1]
            var ok = true
            var done = 0
            for (a in 1..total) {
                if (cancelled) { ok = false; break }
                if (isDownloaded(context, reciterId, surah, a)) {
                    done++
                    onProgress(done, total)
                    continue
                }
                val target = file(context, reciterId, surah, a)
                val tmp = File(target.parentFile, target.name + ".part")
                try {
                    val conn = (URL(url(reciterId, surah, a)).openConnection() as HttpURLConnection).apply {
                        connectTimeout = 20_000
                        readTimeout = 30_000
                        instanceFollowRedirects = true
                        requestMethod = "GET"
                    }
                    if (conn.responseCode !in 200..299) throw IllegalStateException("http " + conn.responseCode)
                    conn.inputStream.use { input ->
                        FileOutputStream(tmp).use { out -> input.copyTo(out, 32 * 1024) }
                    }
                    if (tmp.length() < 1024) throw IllegalStateException("empty")
                    if (!tmp.renameTo(target)) throw IllegalStateException("rename")
                    done++
                    onProgress(done, total)
                } catch (e: Exception) {
                    tmp.delete()
                    ok = false
                    break
                }
            }
            downloadingSurah = 0
            onDone(ok && !cancelled)
        }.start()
    }

    fun deleteSurah(context: Context, reciterId: String, surah: Int) {
        val total = QuranMeta.ayahCounts[surah.coerceIn(1, QuranMeta.SURAH_COUNT) - 1]
        for (a in 1..total) file(context, reciterId, surah, a).delete()
    }
}
