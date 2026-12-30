package com.gprayer.app

import org.junit.Assert.assertEquals
import org.junit.Test
import java.io.File
import org.tukaani.xz.XZInputStream

/**
 * SPEC (محمد، ٢٩ ديسمبر): حرس في البناء — عدد سور كل قارئ في المانيفست لازم يكون له توقيتات،
 * وأي قارئ ناقص يظهر في تقرير البناء. النواقص المعروفة مكتوبة هنا بالنص، فلو قارئ جديد نقص
 * أو قارئ معروف زاد نقصه، الاختبار يفشل ويطبع الجدول.
 */
class TimingsCoverageTest {

    /** النواقص المعروفة بعد جلب توقيتات ٦ قراء (٢٩ ديسمبر ٢٠٢٦). */
    private val knownGaps = mapOf(
        "ahmad-hudhaifi" to 110,
        "khalid-shuraimi" to 73,
        "khalid-ghamdi" to 102,
        "muhammad-luhaidan" to 113
    )

    @Test
    fun everyReciterHasItsSurahsTimed() {
        val assets = File("src/main/assets/content")
        val manifest = assets.resolve("audio_manifest.json").readText()
        val codes = Regex("\"code\"\\s*:\\s*\"([a-z0-9-]+)\"").findAll(manifest).map { it.groupValues[1] }.toList()
        val timings = readTimings(assets.resolve("ayah_timings.json.xz"))
        val report = StringBuilder("\nتغطية التوقيتات لكل قارئ:\n")
        val failures = ArrayList<String>()
        for (code in codes) {
            val surahs = timings[code]?.size ?: 0
            val gap = knownGaps[code]
            report.append("  %-24s %3d/114%s\n".format(code, surahs, if (gap == null) "" else "  (ناقص معروف)"))
            if (gap == null && surahs < 114) failures.add("$code: $surahs/114")
            if (gap != null && surahs < gap) failures.add("$code: $surahs < $gap")
        }
        println(report)
        assertEquals("قراء بلا تغطية كاملة: $failures", emptyList<String>(), failures)
    }

    /** يقرأ ملف xz ويطلع: كود القارئ → عدد السور اللي لها توقيتات. */
    private fun readTimings(file: File): Map<String, Set<String>> {
        val text = XZInputStream(file.inputStream()).bufferedReader().use { it.readText() }
        val out = HashMap<String, Set<String>>()
        val recitersAt = text.indexOf("\"reciters\"")
        var i = recitersAt
        // تحليل بسيط: كل "code":{ ... } ونعدّ مفاتيح السور جواه
        val codeRe = Regex("\"([a-z0-9-]+)\"\\s*:\\s*\\{")
        while (true) {
            val m = codeRe.find(text, i) ?: break
            val code = m.groupValues[1]
            val bodyStart = m.range.last + 1
            val bodyEnd = matchingBrace(text, m.range.last)
            if (bodyEnd < 0) break
            val body = text.substring(bodyStart, bodyEnd)
            val surahs = Regex("\"(\\d{1,3})\"\\s*:\\s*\\[").findAll(body)
                .map { it.groupValues[1] }.filter { it.toIntOrNull() in 1..114 }.toSet()
            out[code] = surahs
            i = bodyEnd + 1
        }
        return out
    }

    private fun matchingBrace(text: String, openIndex: Int): Int {
        var depth = 0
        var i = openIndex
        var inString = false
        while (i < text.length) {
            val c = text[i]
            if (c == '"' && (i == 0 || text[i - 1] != '\\')) inString = !inString
            if (!inString) {
                if (c == '{') depth++
                if (c == '}') {
                    depth--
                    if (depth == 0) return i
                }
            }
            i++
        }
        return -1
    }
}
