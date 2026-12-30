package com.gprayer.app

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * SPEC (محمد، ٢٩ ديسمبر): «ضيف اختبار يتأكد إن ٦٢٣٦ آية كلها موجودة قبل أي تسليم».
 *
 * الخريطة كانت ٦١٣٦ آية: الكاشف كان بيبلع الآية الملاصقة للافتة السورة أو لحد الصفحة،
 * فأول آية بعد اللافتة ماكانش ليها مستطيل (٦:٤٥، ١٢:١، ٥٥:١… إلخ). الاختبار ده بيمنع
 * أي خريطة ناقصة توصل للمستخدم تاني.
 */
class AyahRectMapCompleteTest {

    private val map = File("src/main/assets/mushaf/ayah-rects.json")

    /** عدد آيات كل سورة — المرجع ٦٢٣٦ آية. */
    private val surahAyahs = intArrayOf(
        7, 286, 200, 176, 120, 165, 206, 75, 129, 109, 123, 111, 43, 52, 99, 128,
        111, 110, 98, 135, 112, 78, 118, 64, 77, 227, 93, 88, 69, 60, 34, 30, 73,
        54, 45, 83, 182, 88, 75, 85, 54, 53, 89, 59, 37, 35, 38, 29, 18, 45, 60,
        49, 62, 55, 78, 96, 29, 22, 24, 13, 14, 11, 11, 18, 12, 12, 30, 52, 52,
        44, 28, 28, 20, 56, 40, 31, 50, 40, 46, 42, 29, 19, 36, 25, 22, 17, 19,
        26, 30, 20, 15, 21, 11, 8, 8, 19, 5, 8, 8, 11, 11, 8, 3, 9, 5, 4, 7, 3,
        6, 3, 5, 4, 5, 6
    )

    private val text: String by lazy { map.readText() }

    private fun verseKeys(): Set<String> =
        Regex("\"(\\d{1,3}:\\d{1,3})\"\\s*:").findAll(text).map { it.groupValues[1] }.toSet()

    private fun rects(): List<List<Double>> =
        Regex("\\[\\s*(-?\\d+\\.\\d+)\\s*,\\s*(-?\\d+\\.\\d+)\\s*,\\s*(-?\\d+\\.\\d+)\\s*,\\s*(-?\\d+\\.\\d+)\\s*]")
            .findAll(text)
            .map { m -> (1..4).map { m.groupValues[it].toDouble() } }
            .toList()

    @Test
    fun everyOneOfThe6236VersesHasABox() {
        assertTrue("ayah-rects.json مش موجود", map.exists())
        val keys = verseKeys()
        val missing = ArrayList<String>()
        var expected = 0
        for ((index, count) in surahAyahs.withIndex()) {
            for (a in 1..count) {
                expected++
                if ("${index + 1}:$a" !in keys) missing.add("${index + 1}:$a")
            }
        }
        assertEquals("إجمالي الآيات في المرجع", 6236, expected)
        assertTrue("آيات مش موجودة في الخريطة (${missing.size}): ${missing.take(20)}", missing.isEmpty())
        assertEquals("عدد مفاتيح الآيات في الخريطة", 6236, keys.size)
    }

    @Test
    fun everyPageHasABox() {
        val pages = Regex("\"crop\"\\s*:\\s*\\{").find(text)
        assertTrue("الخريطة مفيهاش crop", pages != null)
        val pageCount = Regex("\"\\d{1,3}\"\\s*:\\s*\\[\\s*0\\.").findAll(text).count()
        assertTrue("عدد الصفحات في crop = $pageCount", pageCount >= 604)
    }

    @Test
    fun noBoxIsADegenerateSliver() {
        val all = rects()
        assertTrue("الخريطة مفيهاش مستطيلات", all.isNotEmpty())
        val bad = all.filter { r ->
            r[2] - r[0] <= 0.004 || r[3] - r[1] <= 0.004 || r.any { it < -0.001 || it > 1.001 }
        }
        assertTrue("مستطيلات غلط (${bad.size}): ${bad.take(5)}", bad.isEmpty())
    }
}
