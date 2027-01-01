package com.gprayer.app.core

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject

/**
 * SPEC: ayah timings — where each verse starts and ends inside a reciter's surah file.
 *
 * Two rules the pack itself states, and both matter more than any other line here:
 *  - Row 0 of a surah is the basmala, not a verse. It is skipped, never counted.
 *  - The verse number in the pack is the verse number of quran_uthmani. No offset, ever.
 */
object AyahTimings {

    /** One verse inside the surah recording, in milliseconds. */
    data class Segment(val ayah: Int, val startMs: Long, val endMs: Long)

    private var reciters: JSONObject? = null

    @Volatile private var loading = false

    /**
     * عيب ٣١ ديسمبر: فك ضغط الحزمة (٤٫٢ ميجا) وparse الـJSON كانوا بيحصلوا على المين ثريد
     * أول ما التظليل يحتاجها — ثواني تجميد وخطر OOM. بنحمّلها في الخلفية مرة واحدة.
     */
    fun preload(context: Context) {
        val app = context.applicationContext
        if (reciters != null || loading) return
        loading = true
        Thread {
            runCatching { root(app) }
            loading = false
        }.apply { name = "ayah-timings-preload"; isDaemon = true }.start()
    }

    /**
     * بند ٦ (مراجعة ١ يناير): مايصحّش الشاشة تستنى فك الضغط وparse ٤٫٢ ميجا. لو التحميل
     * الخلفي لسه شغال بنرجّع null على طول (مفيش توقيتات للحظة دي)، وأول ما يخلص أي نداء
     * تالي بيلاقيها جاهزة. والـOOM بيتلقّط بدل ما يوقّع التطبيق.
     */
    private fun root(context: Context): JSONObject? {
        reciters?.let { return it }
        if (loading) return null
        val loaded = try {
            JSONObject(Assets.unxz(context, "ayah_timings.json.xz")).optJSONObject("reciters")
        } catch (e: OutOfMemoryError) {
            null
        } catch (e: Exception) {
            null
        }
        reciters = loaded
        return loaded
    }

    /** Every verse of a surah, in order, with the basmala row dropped. */
    fun segments(context: Context, reciter: String, surah: Int): List<Segment> {
        val all = root(context) ?: return emptyList()
        val perReciter = all.optJSONObject(reciter) ?: return emptyList()
        val rows = perReciter.optJSONArray(surah.toString()) ?: return emptyList()
        val out = ArrayList<Segment>(rows.length())
        for (i in 0 until rows.length()) {
            val row = rows.optJSONArray(i) ?: continue
            val number = row.optInt(0, -1)
            // Row 0 is the basmala: it is shown as the opening, never treated as a verse.
            if (number <= 0) continue
            out.add(Segment(number, row.optLong(1, 0L), row.optLong(2, 0L)))
        }
        return out
    }

    fun segment(context: Context, reciter: String, surah: Int, ayah: Int): Segment? =
        segments(context, reciter, surah).firstOrNull { it.ayah == ayah }

    /** The verse being recited at a moment of the surah's audio. */
    fun at(context: Context, reciter: String, surah: Int, positionMs: Long): Segment? =
        segments(context, reciter, surah).lastOrNull { it.startMs <= positionMs }

    fun hasTimings(context: Context, reciter: String): Boolean =
        root(context)?.has(reciter) == true

    /** True when the surah's first row is the basmala (every surah except 1 and 9). */
    fun startsWithBasmala(context: Context, reciter: String, surah: Int): Boolean {
        val all = root(context) ?: return false
        val rows = all.optJSONObject(reciter)?.optJSONArray(surah.toString()) ?: return false
        val first = rows.optJSONArray(0) ?: return false
        return first.optInt(0, -1) == 0
    }

    fun surahCount(context: Context, reciter: String): Int {
        val perReciter = root(context)?.optJSONObject(reciter) ?: return 0
        return perReciter.length()
    }
}
