package com.gprayer.app.core

import android.content.Context
import java.io.File
import java.net.HttpURLConnection
import java.net.URL

/**
 * The 604 pages as parts of twenty, one set for each reading.
 *
 * SPEC (محمد): «مجموعتين منفصلتين (نهاري وليلي)، التطبيق ينزّل اللي على الثيم النشط بس، وكل ثيم
 * يتقسم أجزاء (~٢٠ صفحة/جزء، ~٣.٥ ميجا) تنزيل تدريجي عند الحاجة… الصور نفسها تفضل بايت-بايت
 * زي المصدر». So a part is only a way to fetch twenty of the source's own files; nothing is
 * re-packed, re-encoded or resized, and each page keeps its published SHA-256 and size.
 */
object MushafParts {

    const val PAGES_PER_PART = 20
    val PART_COUNT = (MushafImages.PAGE_COUNT + PAGES_PER_PART - 1) / PAGES_PER_PART

    fun firstPage(part: Int): Int = (part - 1) * PAGES_PER_PART + 1

    fun lastPage(part: Int): Int = (firstPage(part) + PAGES_PER_PART - 1).coerceAtMost(MushafImages.PAGE_COUNT)

    fun pages(part: Int): IntRange = firstPage(part)..lastPage(part)

    /** The part a page belongs to. */
    fun partOf(page: Int): Int = ((page - 1) / PAGES_PER_PART) + 1

    /** The part's own size as the source serves it, light or dark. */
    fun sizeBytes(context: Context, part: Int, night: Boolean = false): Long =
        pages(part).sumOf { MushafImages.fact(context, it, night)?.size ?: 0L }

    fun isReady(context: Context, part: Int, night: Boolean = false): Boolean =
        pages(part).all { MushafImages.isBundled(it) || MushafImages.isDownloaded(context, it, night) }

    fun readyCount(context: Context, night: Boolean = false): Int =
        (1..PART_COUNT).count { isReady(context, it, night) }

    /** حجم أي مدى صفحات (سورة مثلًا) قبل التنزيل. */
    fun sizeOf(context: Context, range: IntRange): Long =
        range.sumOf { MushafImages.fact(context, it, false)?.size ?: 0L }

    /** هل كل صفحات المدى موجودة على الجهاز (أو مدمجة)؟ */
    fun isRangeReady(context: Context, range: IntRange): Boolean =
        range.all { MushafImages.isBundled(it) || MushafImages.isDownloaded(context, it) }

    /** تنزيل أي مدى صفحات، بتقدّم ٠..١٠٠ جواه. */
    fun fetchRange(context: Context, range: IntRange, onProgress: (Int) -> Unit = {}): Boolean {
        val pages = range.filter { it in 1..MushafImages.PAGE_COUNT }
        if (pages.isEmpty()) return true
        for ((i, page) in pages.withIndex()) {
            if (!fetchPage(context, page)) return false
            onProgress((i + 1) * 100 / pages.size)
        }
        return true
    }

    /**
     * Fetches one page and keeps it only if it matches the published digest.
     * Returns true when the page is on the device afterwards.
     */
    fun fetchPage(context: Context, page: Int, night: Boolean = false): Boolean {
        // الصفحات المدمجة في الـAPK موجودة أصلًا — مش محتاجة تنزيل ولا مساحة على الجهاز.
        // الصفحة المدمجة (١) موجودة بنسختيها النهاري والليلي — مش محتاجة تنزيل في أي وضع.
        if (MushafImages.isBundled(page)) return true
        if (MushafImages.isDownloaded(context, page, night)) return true
        for (url in MushafImages.urls(page, night)) {
            val bytes = read(context, url) ?: continue
            if (MushafImages.save(context, page, bytes, night) != null) {
                MushafLog.record(context, "صفحة " + page + " نزلت (" + bytes.size + " بايت)")
                return true
            }
            MushafLog.record(context, "صفحة " + page + ": البايتات مش مطابقة للبصمة")
        }
        MushafLog.record(context, "صفحة " + page + ": فشل من كل المصادر")
        return false
    }

    /** Fetches a whole part, reporting 0..100 inside it. */
    fun fetchPart(context: Context, part: Int, night: Boolean = false, onProgress: (Int) -> Unit = {}): Boolean {
        val range = pages(part)
        for ((i, page) in range.withIndex()) {
            if (!fetchPage(context, page, night)) return false
            onProgress((i + 1) * 100 / range.count())
        }
        return true
    }

    private fun read(context: Context, url: String): ByteArray? {
        val host = runCatching { URL(url).host }.getOrDefault(url)
        val conn = (URL(url).openConnection() as HttpURLConnection).apply {
            connectTimeout = 20_000
            readTimeout = 30_000
        }
        return try {
            conn.connect()
            val code = conn.responseCode
            if (code != 200) {
                MushafLog.record(context, "HTTP " + code + " ← " + host)
                return null
            }
            conn.inputStream.use { it.readBytes() }
        } catch (e: Exception) {
            MushafLog.record(context, (e.javaClass.simpleName.ifEmpty { "خطأ" }) + " ← " + host)
            null
        } finally {
            conn.disconnect()
        }
    }

    /**
     * سجل صغير لسبب فشل التنزيل، ظاهر للمستخدم: بيتكتب في `mushaf-download.log` جوه التطبيق
     * وكمان بيتعرض في كارت الخطأ — عشان «مش بيفتح» تبقى سبب معروف مش شاشة فاضية.
     */
    object MushafLog {
        private const val FILE = "mushaf-download.log"
        private const val MAX_LINES = 200

        fun record(context: Context, line: String) {
            android.util.Log.w("GPrayerMushaf", line)
            runCatching {
                val f = File(context.filesDir, FILE)
                val old = if (f.exists()) f.readLines().filter { it.isNotBlank() }.takeLast(MAX_LINES - 1) else emptyList()
                f.writeText((old + line).joinToString("\n") + "\n")
            }
        }

        fun last(context: Context): String? = runCatching {
            val f = File(context.filesDir, FILE)
            if (!f.exists()) null else f.readLines().lastOrNull { it.isNotBlank() }
        }.getOrNull()
    }

    /** A short human size in the interface's own digits, e.g. «٣٫٤». */
    fun sizeLabel(bytes: Long): String {
        val mb = bytes / 1_048_576.0
        val text = String.format(java.util.Locale.US, "%.1f", mb).replace(".", "٫")
        return Digits.of(text)
    }

}
