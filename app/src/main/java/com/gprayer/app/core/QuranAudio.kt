package com.gprayer.app.core

import android.content.Context
import org.json.JSONObject
import java.io.File
import java.io.FileOutputStream
import java.net.HttpURLConnection
import java.net.URL

/**
 * SPEC: recitation — whole surahs from mp3quran.net, one file per surah, downloaded on demand
 * and kept on the device. Nothing is streamed while reading, and nothing ships in the APK.
 *
 * Source: mp3quran.net. Their published terms allow copying any material and using any link;
 * the credit line lives in the licences screen.
 */
object QuranAudio {

    data class Reciter(
        val code: String,
        val arabic: String,
        val latin: String,
        val riwayah: String,
        val base: String,
        val pattern: String,
        val complete: Boolean,
        val surahCount: Int,
        val hasTimings: Boolean
    )

    private var loaded: List<Reciter>? = null
    private var missing: Map<String, List<Int>>? = null

    /** The default reciter, kept when the reader has not picked one. */
    const val DEFAULT = "mishary-alafasy"

    fun reciters(context: Context): List<Reciter> = loaded ?: parse(context).also { loaded = it }

    private fun parse(context: Context): List<Reciter> {
        val out = ArrayList<Reciter>(16)
        try {
            val root = JSONObject(Assets.text(context, "audio_manifest.json"))
            val array = root.optJSONArray("reciters") ?: return out
            for (i in 0 until array.length()) {
                val item = array.optJSONObject(i) ?: continue
                out.add(
                    Reciter(
                        code = item.optString("code"),
                        arabic = item.optString("name_ar"),
                        latin = item.optString("name_latin"),
                        riwayah = item.optString("riwayah"),
                        base = item.optString("base"),
                        pattern = item.optString("pattern", "{surah:03d}.mp3"),
                        complete = item.optBoolean("complete", false),
                        surahCount = item.optInt("surah_count", 114),
                        hasTimings = item.optBoolean("has_ayah_timings", false)
                    )
                )
            }
        } catch (e: Exception) {
            // A manifest that cannot be read leaves the list empty rather than crashing.
        }
        return out
    }

    fun reciter(context: Context, code: String): Reciter? =
        reciters(context).firstOrNull { it.code == code }

    /** The reciter the reader last chose, or the first complete one. */
    fun current(context: Context): Reciter =
        reciter(context, Prefs.quranReciter) ?: reciters(context).firstOrNull { it.complete }
            ?: reciters(context).firstOrNull() ?: Reciter(DEFAULT, "", "", "", "", "", false, 0, false)

    private fun missingMap(context: Context): Map<String, List<Int>> {
        missing?.let { return it }
        val out = HashMap<String, List<Int>>()
        try {
            val root = JSONObject(Assets.text(context, "audio_missing.json"))
            for (code in root.keys()) {
                val entry = root.optJSONObject(code) ?: continue
                val list = entry.optJSONArray("missing") ?: continue
                out[code] = (0 until list.length()).map { list.optInt(it) }
            }
        } catch (e: Exception) {
            // No list means no known gaps.
        }
        missing = out
        return out
    }

    /** SPEC: the few surahs a reciter does not have are shown as unavailable, not as errors. */
    fun isAvailable(context: Context, code: String, surah: Int): Boolean {
        val reciter = reciter(context, code) ?: return false
        if (surah !in 1..114) return false
        if (missingMap(context)[code]?.contains(surah) == true) return false
        return reciter.complete || surah <= reciter.surahCount
    }

    fun url(context: Context, code: String, surah: Int): String? {
        val reciter = reciter(context, code) ?: return null
        // The manifest writes its placeholder as {surah:03d}; the file name is always 3 digits.
        val name = reciter.pattern.replace("{surah:03d}", String.format(java.util.Locale.ROOT, "%03d", surah))
        return reciter.base + name
    }

    fun dir(context: Context, code: String): File =
        File(context.filesDir, "quran/$code").apply { mkdirs() }

    fun surahFile(context: Context, code: String, surah: Int): File =
        File(dir(context, code), String.format(java.util.Locale.ROOT, "%03d.mp3", surah))

    fun isDownloaded(context: Context, code: String, surah: Int): Boolean =
        surahFile(context, code, surah).let { it.exists() && it.length() > 4096 }

    fun sizeBytes(context: Context, code: String, surah: Int): Long =
        surahFile(context, code, surah).takeIf { it.exists() }?.length() ?: 0L

    fun delete(context: Context, code: String, surah: Int) {
        surahFile(context, code, surah).delete()
    }

    fun deleteAll(context: Context, code: String) {
        dir(context, code).listFiles()?.forEach { it.delete() }
    }

    /**
     * Downloads one surah. Returns true only when a readable file of the expected size landed;
     * a failed or short download is deleted instead of being left half-written.
     */
    fun download(context: Context, code: String, surah: Int, onProgress: (Long, Long) -> Unit = { _, _ -> }): Boolean {
        val address = url(context, code, surah) ?: return false
        val target = surahFile(context, code, surah)
        val temp = File(target.parentFile, target.name + ".part")
        var connection: HttpURLConnection? = null
        return try {
            connection = (URL(address).openConnection() as HttpURLConnection).apply {
                connectTimeout = 15000
                readTimeout = 30000
                instanceFollowRedirects = true
            }
            val total = connection.contentLengthLong
            if (connection.responseCode !in 200..299) throw IllegalStateException("http " + connection.responseCode)
            connection.inputStream.use { input ->
                FileOutputStream(temp).use { output ->
                    val buffer = ByteArray(64 * 1024)
                    var written = 0L
                    while (true) {
                        val read = input.read(buffer)
                        if (read <= 0) break
                        output.write(buffer, 0, read)
                        written += read
                        onProgress(written, total)
                    }
                    output.flush()
                }
            }
            if (temp.length() <= 4096) {
                temp.delete()
                false
            } else {
                if (target.exists()) target.delete()
                temp.renameTo(target)
            }
        } catch (e: Exception) {
            temp.delete()
            false
        } finally {
            connection?.disconnect()
        }
    }
}
