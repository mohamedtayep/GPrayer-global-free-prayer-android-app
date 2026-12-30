package com.gprayer.app.core

import android.content.Context
import org.json.JSONObject
import java.io.File
import java.net.HttpURLConnection
import java.net.URL
import java.util.concurrent.Executors

/**
 * SPEC (محمد، ٢٩ ديسمبر): التوقيتات مش كلها جوه الـAPK — ١٥٤ قارئ × ١١٤ سورة = حجم ضخم.
 * اللي مدمج بيفضل مدمج، وأي قارئ تاني توقيتات سورته بتتنزّل أول مرة تتشغّل، بتتخزن على الجهاز،
 * وبعدها بتتقرا من الملف أوفلاين.
 *
 * المصدر: `https://api.mp3quran.net/v4/recitations/{recitation_code}/surahs/{n}/ayah-timings`
 * → `data.ayahs` = [[ayah, startMs, endMs], ...]؛ مدخل الآية ٠ (البسملة) بيتجاهل.
 */
object ReciterTimings {

    private const val API = "https://api.mp3quran.net/v4/recitations/"

    private val io = Executors.newSingleThreadExecutor { r ->
        Thread(r, "ayah-timings").apply { isDaemon = true }
    }

    private val inFlight = java.util.Collections.synchronizedSet(HashSet<String>())

    fun dir(context: Context): File = File(context.filesDir, "ayah-timings").apply { mkdirs() }

    fun file(context: Context, code: String, surah: Int): File =
        File(File(dir(context), code), "$surah.json")

    /** التوقيتات المخزّنة لسورة، أو فاضية لو لسه ما نزلتش. */
    fun load(context: Context, code: String, surah: Int): List<AyahTimeline.Segment> {
        val f = file(context, code, surah)
        if (!f.exists() || f.length() < 16) return emptyList()
        return runCatching {
            val rows = JSONObject(f.readText()).optJSONArray("ayahs") ?: return emptyList()
            val out = ArrayList<AyahTimeline.Segment>(rows.length())
            for (i in 0 until rows.length()) {
                val row = rows.optJSONArray(i) ?: continue
                val ayah = row.optInt(0, -1)
                if (ayah <= 0) continue
                out.add(AyahTimeline.Segment(ayah, row.optLong(1, 0L), row.optLong(2, 0L)))
            }
            out
        }.getOrDefault(emptyList())
    }

    fun has(context: Context, code: String, surah: Int): Boolean = load(context, code, surah).isNotEmpty()

    /**
     * ينزّل توقيتات السورة لو مش موجودة، وينادي [onDone] على الـmain thread بالنتيجة.
     * الفشل مش خطأ مزعج: الصوت بيكمل والتظليل بيقف (الحرس الموجود).
     */
    fun ensure(
        context: Context,
        code: String,
        recitationCode: String,
        surah: Int,
        onDone: (Boolean) -> Unit = {}
    ) {
        if (has(context, code, surah)) { onDone(true); return }
        if (recitationCode.isBlank()) { onDone(false); return }
        val key = "$code/$surah"
        if (!inFlight.add(key)) return
        val app = context.applicationContext
        io.execute {
            var ok = false
            try {
                val url = URL(API + recitationCode + "/surahs/" + surah + "/ayah-timings")
                val conn = (url.openConnection() as HttpURLConnection).apply {
                    connectTimeout = 15000
                    readTimeout = 20000
                    setRequestProperty("Accept", "application/json")
                }
                val body = conn.inputStream.bufferedReader().use { it.readText() }
                conn.disconnect()
                val ayahs = JSONObject(body).optJSONObject("data")?.optJSONArray("ayahs")
                if (ayahs != null && ayahs.length() > 0) {
                    val out = JSONObject()
                    out.put("surah", surah)
                    out.put("ayahs", ayahs)
                    val target = file(app, code, surah)
                    target.parentFile?.mkdirs()
                    target.writeText(out.toString())
                    ok = load(app, code, surah).isNotEmpty()
                }
            } catch (e: Exception) {
                android.util.Log.w("GPrayerRects", "timings download failed for $key: ${e.message}")
            } finally {
                inFlight.remove(key)
            }
            val result = ok
            android.os.Handler(android.os.Looper.getMainLooper()).post { onDone(result) }
        }
    }
}
