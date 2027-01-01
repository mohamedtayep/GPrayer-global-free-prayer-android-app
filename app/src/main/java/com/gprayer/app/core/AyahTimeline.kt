package com.gprayer.app.core

import android.content.Context

/**
 * SPEC: listening — the surah recording cut into verses, one after another.
 *
 * The timings pack is not complete for every reciter: a verse can be missing, a surah can be
 * timed only in part, and a few packs repeat a verse number. The cut here is therefore always
 * continuous: a verse ends where the next one starts, so the player never falls back to the
 * start of the file, and no second of the recitation is skipped or played twice.
 *
 * When too much of a surah is missing, the surah is reported as not timed at all: the bar then
 * plays it whole and says so, instead of cutting it in the wrong places.
 */
object AyahTimeline {

    /** One verse of the recording, in milliseconds from the start of the file. */
    data class Segment(val ayah: Int, val startMs: Long, val endMs: Long) {
        val lengthMs: Long get() = (endMs - startMs).coerceAtLeast(0L)
    }

    /** More missing verses than this share of the surah and it is not cut per verse. */
    private const val MAX_MISSING_SHARE = 0.15

    /** Used only for verses missing at the very end of a file whose total length is unknown. */
    private const val FALLBACK_MS = 4000L

    private val cache = HashMap<String, List<Segment>>()

    private fun key(code: String, surah: Int): String = "$code|$surah"

    /**
     * Every verse of the surah, in order, from 1 to the surah's last verse. An empty list means
     * the surah is not timed for this reciter: the recording is played whole.
     */
    fun of(context: Context, code: String, surah: Int): List<Segment> {
        if (surah !in 1..QuranMeta.SURAH_COUNT) return emptyList()
        val cacheKey = key(code, surah)
        synchronized(cache) { cache[cacheKey]?.let { return it } }

        val total = QuranMeta.ayahCounts[surah - 1]
        val known = AyahTimings.segments(context, code, surah)
        var built = build(known, total)
        // مش مدمج؟ التوقيتات اللي اتنزّلت عند الطلب (ReciterTimings) هي المصدر.
        if (built.isEmpty()) {
            val disk = ReciterTimings.load(context, code, surah)
                .map { AyahTimings.Segment(it.ayah, it.startMs, it.endMs) }
            built = build(disk, total)
        }
        if (built.isNotEmpty()) synchronized(cache) { cache[cacheKey] = built }
        return built
    }

    fun segment(context: Context, code: String, surah: Int, ayah: Int): Segment? =
        of(context, code, surah).firstOrNull { it.ayah == ayah }

    /** True when this surah can follow the recitation verse by verse. */
    fun isTimed(context: Context, code: String, surah: Int): Boolean =
        of(context, code, surah).isNotEmpty()

    /**
     * How many verses of the surah the pack has no timing for.
     *
     * بند ٣٠ (من المراجعة): الدالة كانت بتقرا التوقيتات المدمجة بس، زيها زي `of()` قبل
     * الإصلاح — فسورة توقيتاتها اتنزّلت عند الطلب كانت بتتحسب «ناقصة كلها» وهي كاملة.
     * نفس مصدر `of()` بالظبط: المدمج الأول، ولو فاضي يبقى اللي على القرص.
     */
    fun missing(context: Context, code: String, surah: Int): Int {
        if (surah !in 1..QuranMeta.SURAH_COUNT) return 0
        val total = QuranMeta.ayahCounts[surah - 1]
        var known = AyahTimings.segments(context, code, surah).map { it.ayah }.toSet()
        if (known.isEmpty()) {
            known = ReciterTimings.load(context, code, surah).map { it.ayah }.toSet()
        }
        var missing = 0
        for (ayah in 1..total) if (ayah !in known) missing++
        return missing
    }

    /** Drops the memoised cuts, after the reciter or the pack changes. */
    fun forget() {
        synchronized(cache) { cache.clear() }
    }

    // ---- the cut itself -----------------------------------------------------

    private fun build(known: List<AyahTimings.Segment>, total: Int): List<Segment> {
        if (known.isEmpty() || total <= 0) return emptyList()

        // A pack may repeat a verse number: the first start and the last end are the verse.
        val starts = HashMap<Int, Long>(known.size)
        val ends = HashMap<Int, Long>(known.size)
        for (row in known) {
            if (row.ayah !in 1..total) continue
            if (!starts.containsKey(row.ayah)) starts[row.ayah] = row.startMs
            val previous = ends[row.ayah]
            ends[row.ayah] = if (previous == null) row.endMs else maxOf(previous, row.endMs)
        }
        if (starts.isEmpty()) return emptyList()

        val missing = total - starts.size
        if (missing > total * MAX_MISSING_SHARE) return emptyList()

        val out = ArrayList<Segment>(total)
        var cursor = 0L
        var ayah = 1
        while (ayah <= total) {
            val start = starts[ayah]
            if (start != null) {
                val begin = maxOf(start, cursor)
                val end = maxOf(ends[ayah] ?: begin, begin + 1)
                out.add(Segment(ayah, begin, end))
                cursor = end
                ayah++
                continue
            }
            // A run of verses with no timing: the room between the verse before it and the
            // verse after it is shared between them, so the recitation runs on unbroken.
            var run = ayah
            while (run <= total && starts[run] == null) run++
            val count = run - ayah
            val nextStart = if (run <= total) starts[run] else null
            val span = if (nextStart != null) {
                (nextStart - cursor).coerceAtLeast(0L)
            } else {
                // Nothing after it in the pack: give each verse the length of the one before.
                val lastLength = out.lastOrNull()?.lengthMs?.takeIf { it > 0L } ?: FALLBACK_MS
                lastLength * count
            }
            val step = span / count
            for (index in 0 until count) {
                val begin = cursor + step * index
                val end = if (index == count - 1) cursor + span else begin + step
                out.add(Segment(ayah + index, begin, maxOf(end, begin + 1)))
            }
            cursor += span
            ayah = run
        }
        return out
    }
}
