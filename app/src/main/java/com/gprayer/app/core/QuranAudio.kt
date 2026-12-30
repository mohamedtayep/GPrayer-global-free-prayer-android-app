package com.gprayer.app.core

import android.content.Context
import org.json.JSONObject
import java.io.File
import java.io.FileInputStream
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
        val hasTimings: Boolean,
        /** False when the source's own files for this reader are unusable, checked, not guessed. */
        val downloadable: Boolean = true,
        /** مسار التوقيتات على الطلب: {recitation_code} في كتالوج mp3quran (زي muhammad-luhaidan/r1). */
        val recitationCode: String = ""
    )

    private var loaded: List<Reciter>? = null
    private var missing: Map<String, List<Int>>? = null

    /** The default reciter, kept when the reader has not picked one. */
    const val DEFAULT = "ahmad-ajmi"

    /** Test seam: where a download reads from, so the whole path can run against a local server. */
    internal var addressOverride: ((code: String, surah: Int) -> String)? = null

    /** Below this a file cannot hold even a short verse, so it is not a finished download. */
    private const val MIN_FILE_BYTES = 8L * 1024L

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
                        hasTimings = item.optBoolean("has_ayah_timings", false),
                        downloadable = item.optBoolean("downloadable", true),
                        recitationCode = item.optString("recitation_code", "")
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

    /**
     * SPEC (محمد، ٢٩ ديسمبر): الرابط البديل مايتشغّلش غير لما يكون معاه سجل فحص ناجح.
     *
     * الحكاية: رابط tvquran لسورة ٥٦ عند الغامدي كان سورة الممتحنة، ورابط الحذيفي ٣٧ كان
     * بيبدأ من آية ٧٥ — الاتنين كانوا بيشتغلوا عادي. المدة لوحدها مش بتمسك العيب (٧٩٣ ث =
     * ٠٫٧٠ من وسيط سورة ٣٧، و٤٧٥ ث = ٠٫٨٧ من وسيط ٥٦)، فالسجل بيسجّل الفحصين: المدة،
     * وتطابق أول/آخر آية مع النص العثماني. اللي مش متفحص = مش مستخدم.
     */
    data class Override(val url: String, val durationMs: Long)

    /** السور اللي mp3quran ناقصها: رابط مخصص لكل سورة، من غير ما نلمس الـbase ولا التوقيتات. */
    private var overrides: Map<String, Map<Int, Override>>? = null

    private fun overrideMap(context: Context): Map<String, Map<Int, Override>> {
        overrides?.let { return it }
        val out = HashMap<String, Map<Int, Override>>()
        try {
            val root = JSONObject(Assets.text(context, "audio_overrides.json"))
            val reciters = root.optJSONObject("reciters") ?: JSONObject()
            for (code in reciters.keys()) {
                val entry = reciters.optJSONObject(code) ?: continue
                val map = HashMap<Int, Override>()
                for (key in entry.keys()) {
                    val surah = key.toIntOrNull() ?: continue
                    val item = entry.optJSONObject(key) ?: continue
                    // سجل الفحص هو الشرط: رابط من غير ok=true مايتستخدمش، ويرجع للـbase.
                    if (!item.optBoolean("ok", false)) continue
                    val link = item.optString("url", "")
                    if (link.isBlank()) continue
                    map[surah] = Override(link, item.optLong("duration_ms", 0L))
                }
                if (map.isNotEmpty()) out[code] = map
            }
        } catch (e: Exception) {
            // مفيش خريطة = مفيش استثناءات، والـbase زي ما هو.
        }
        overrides = out
        return out
    }

    /** المدة اللي الملف اتفحص عليها — 0 لو مفيش سجل (ملف من الـbase أو سورة مش متفحصة). */
    fun overrideDurationMs(context: Context, code: String, surah: Int): Long =
        overrideMap(context)[code]?.get(surah)?.durationMs ?: 0L

    /**
     * SPEC: الملف اللي مدته اتغيّرت عن اللي اتفحص عليها اتغيّر عند المصدر، فمايتشغّلش.
     * السماحية ١٠٪ أو ١٥ ثانية (اللي أكبر) — الفروق الحقيقية بين ffprobe والمشغّل أجزاء من الثانية.
     */
    fun durationOff(verifiedMs: Long, actualMs: Long): Boolean {
        if (verifiedMs <= 0L || actualMs <= 0L) return false
        val diff = kotlin.math.abs(actualMs - verifiedMs)
        return diff > maxOf(15_000L, verifiedMs / 10)
    }

    fun url(context: Context, code: String, surah: Int): String? {
        // الرابط المخصص الأول: السورة موجودة عند مصدر تاني، والتوقيتات بتفضل مربوطة بالقارئ
        overrideMap(context)[code]?.get(surah)?.let { return it.url }
        // بند ٧٩ (من المراجعة): السورة اللي مش عند القارئ كان الـCDN بيرد عليها ٣٠٢ ويوصّل
        // لتسجيل قارئ تاني، والبث بيتابعه بصمت — يعني المستخدم يسمع قارئ مش اللي اختاره.
        // التنزيل كان محمي (مفيش متابعة تحويل)، والبث لأ. دلوقتي الاتنين بيقفوا على نفس
        // الفحص: سورة مش متاحة عند القارئ = مفيش رابط، والشاشة بتقول كده صراحةً.
        if (!isAvailable(context, code, surah)) return null
        val reciter = reciter(context, code) ?: return null
        // The manifest writes its placeholder as {surah:03d}; the file name is always 3 digits.
        val name = reciter.pattern.replace("{surah:03d}", String.format(java.util.Locale.ROOT, "%03d", surah))
        return reciter.base + name
    }

    fun dir(context: Context, code: String): File =
        File(context.filesDir, "quran/$code").apply { mkdirs() }

    fun surahFile(context: Context, code: String, surah: Int): File =
        File(dir(context, code), String.format(java.util.Locale.ROOT, "%03d.mp3", surah))

    /**
     * SPEC: a surah counts as downloaded only when the whole file landed and it is an MP3.
     * A half-written or cut-off file is a download that failed, never a file to play.
     */
    fun isDownloaded(context: Context, code: String, surah: Int): Boolean =
        isComplete(context, code, surah)

    /** True when the file is on the device, long enough to be a recitation, and an MP3. */
    fun isComplete(context: Context, code: String, surah: Int): Boolean {
        val file = surahFile(context, code, surah)
        if (!file.exists() || file.length() < MIN_FILE_BYTES) return false
        val head = ByteArray(3)
        return try {
            FileInputStream(file).use { it.read(head) }
            looksLikeMp3(head)
        } catch (e: Exception) {
            false
        }
    }

    /** An ID3 tag or an MPEG frame sync: the two ways an mp3 file starts. */
    fun looksLikeMp3(head: ByteArray): Boolean {
        if (head.size >= 3 &&
            head[0] == 'I'.code.toByte() &&
            head[1] == 'D'.code.toByte() &&
            head[2] == '3'.code.toByte()
        ) return true
        if (head.size >= 2) {
            val first = head[0].toInt() and 0xFF
            val second = head[1].toInt() and 0xFF
            if (first == 0xFF && (second and 0xE0) == 0xE0) return true
        }
        return false
    }

    /** Surahs the reciter offers that are not on the device in a playable state. */
    fun missingOrBroken(context: Context, code: String): List<Int> {
        val out = ArrayList<Int>()
        for (surah in 1..114) {
            if (!isAvailable(context, code, surah)) continue
            if (!isComplete(context, code, surah)) out.add(surah)
        }
        return out
    }

    fun sizeBytes(context: Context, code: String, surah: Int): Long =
        surahFile(context, code, surah).takeIf { it.exists() }?.length() ?: 0L

    fun delete(context: Context, code: String, surah: Int) {
        surahFile(context, code, surah).delete()
        File(dir(context, code), String.format(java.util.Locale.ROOT, "%03d.mp3.part", surah)).delete()
    }

    fun deleteAll(context: Context, code: String) {
        dir(context, code).listFiles()?.forEach { it.delete() }
    }

    /**
     * Downloads one surah. Returns true only when a readable file of the expected size landed;
     * a failed or short download is deleted instead of being left half-written.
     */
    /**
     * SPEC: a download that was cut resumes where it stopped instead of starting again.
     *
     * The bytes already on disk are kept in a `.part` file and the request asks for the rest
     * with a Range header; a server that ignores the header starts from zero, which is why the
     * existing file is thrown away in that case.
     */
    /** Why a download failed, in words the screen can show. */
    enum class Failure { NO_ADDRESS, NETWORK, HTTP, DISK, NOT_AUDIO }

    data class Result(val ok: Boolean, val failure: Failure? = null, val detail: String = "")

    fun download(context: Context, code: String, surah: Int, onProgress: (Long, Long) -> Unit = { _, _ -> }): Boolean =
        downloadResult(context, code, surah, onProgress).ok

    fun downloadResult(context: Context, code: String, surah: Int, onProgress: (Long, Long) -> Unit = { _, _ -> }): Result {
        val address = addressOverride?.invoke(code, surah) ?: url(context, code, surah)
            ?: return Result(false, Failure.NO_ADDRESS, code + "/" + surah)
        val target = surahFile(context, code, surah)
        val temp = File(target.parentFile, target.name + ".part")
        var connection: HttpURLConnection? = null
        return try {
            connection = (URL(address).openConnection() as HttpURLConnection).apply {
                connectTimeout = 15000
                readTimeout = 30000
                // عيب (٢٩ ديسمبر): الـCDN بيرد ٣٠٢ على السور الناقصة عند قارئ ويوصّل لتسجيل
                // قارئ تاني — والتطبيق كان بيحفظه باسم القارئ المختار. مفيش متابعة تلقائية،
                // وأي ٣xx يعتبر «السورة مش موجودة» مش ملف يتنزّل.
                instanceFollowRedirects = false
            }
            val already = if (temp.exists()) temp.length() else 0L
            if (already > 0) connection.setRequestProperty("Range", "bytes=" + already + "-")
            val total = connection.contentLengthLong + already
            if (connection.responseCode in 300..399) {
                // تحويل = ملف مش بتاع القارئ ده؛ مننزّلوش ومنسيبش جزء محفوظ
                temp.delete()
                return Result(false, Failure.HTTP, "redirect " + connection.responseCode + " " +
                    (connection.getHeaderField("Location") ?: ""))
            }
            if (connection.responseCode !in 200..299) {
                // 416 means the part file is longer than the file itself: it is unusable.
                if (connection.responseCode == 416) temp.delete()
                return Result(false, Failure.HTTP, "http " + connection.responseCode)
            }
            val resuming = already > 0 && connection.responseCode == 206
            connection.inputStream.use { input ->
                FileOutputStream(temp, resuming).use { output ->
                    val buffer = ByteArray(64 * 1024)
                    var written = if (resuming) already else 0L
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
            // SPEC: the length the server promised is the length the file must have, and the
            // file must still be an MP3. Anything else is deleted instead of kept.
            val promised = if (resuming) connection.contentLengthLong + already else connection.contentLengthLong
            if (promised > 0 && temp.length() != promised) {
                temp.delete()
                return Result(false, Failure.NETWORK, "short file")
            }
            if (temp.length() < MIN_FILE_BYTES) {
                temp.delete()
                return Result(false, Failure.DISK, "too small")
            }
            val head = ByteArray(3)
            FileInputStream(temp).use { it.read(head) }
            if (!looksLikeMp3(head)) {
                temp.delete()
                return Result(false, Failure.NOT_AUDIO, "not an mp3")
            }
            if (target.exists()) target.delete()
            if (!temp.renameTo(target)) {
                temp.delete()
                return Result(false, Failure.DISK, "rename failed")
            }
            Result(true)
        } catch (e: Exception) {
            // A network failure keeps the bytes already on disk, so the next try resumes. Only a
            // failure that could never be resumed throws the part file away.
            if (e !is java.io.IOException) temp.delete()
            Result(false, Failure.NETWORK, e.javaClass.simpleName + ": " + (e.message ?: ""))
        } finally {
            connection?.disconnect()
        }
    }
    /**
     * اسم القارئ بلغة الواجهة: العربي بالحروف العربية، وأي لغة تانية بالحروف اللاتينية.
     * عيب محمد (٢٨ ديسمبر): شريط التلاوة بالإنجليزي كان بيقول «Reciter: أحمد بن علي العجمي».
     */
    fun displayName(context: android.content.Context, reciter: Reciter?): String {
        if (reciter == null) return DEFAULT
        val latin = reciter.latin.trim()
        return if (com.gprayer.app.core.LocaleHelper.tag() == "ar" || latin.isEmpty()) reciter.arabic else latin
    }

}
