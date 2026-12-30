package com.gprayer.app

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * SPEC (محمد، ٢٩ ديسمبر): «ضيف فحص في البناء يرفض أي خريطة مستطيلات مش مطابقة لمقاس الصفحات».
 *
 * الخريطة كانت متعملة على صفحات ١٠٨٠×٢٦١٢ والمدمج بقى ١٠٨٠×٢١٦٠، فالتظليل طلع فوق السطر.
 * الاختبار ده بيمسك أي اختلاف بين مقاس الخريطة ومقاس الصفحات المدمجة قبل البناء.
 */
class RectMapSizeTest {

    private val assets = File("src/main/assets/mushaf")
    private val map = File(assets, "ayah-rects.json")

    @Test
    fun rectMapDeclaresThePageSize() {
        assertTrue("ayah-rects.json مش موجود", map.exists())
        val text = map.readText()
        val size = Regex("\"size\"\\s*:\\s*\\[\\s*(\\d+)\\s*,\\s*(\\d+)\\s*]").find(text)
        assertTrue("الخريطة لازم تعلن مقاسها في size", size != null)
        assertEquals("عرض الخريطة", 1080, size!!.groupValues[1].toInt())
        assertEquals("طول الخريطة", 2160, size.groupValues[2].toInt())
    }

    @Test
    fun everyBundledPageHasTheMapSize() {
        val text = map.readText()
        val size = Regex("\"size\"\\s*:\\s*\\[\\s*(\\d+)\\s*,\\s*(\\d+)\\s*]").find(text)!!
        val w = size.groupValues[1].toInt()
        val h = size.groupValues[2].toInt()
        val pages = assets.listFiles()?.filter { it.name.matches(Regex("p\\d+\\.(png|webp)")) } ?: emptyList()
        assertTrue("مفيش صفحات مدمجة", pages.isNotEmpty())
        for (page in pages) {
            val (pw, ph) = if (page.name.endsWith(".png")) pngSize(page) else webpSize(page)
            assertEquals("${page.name}: العرض مش مطابق للخريطة", w, pw)
            assertEquals("${page.name}: الطول مش مطابق للخريطة", h, ph)
        }
    }

    @Test
    fun everyRectIsARelativeFraction() {
        val text = map.readText()
        val bad = Regex("-?\\d+\\.\\d+").findAll(text).map { it.value.toDouble() }
            .filter { it < -0.001 || it > 1.001 }.take(5).toList()
        assertTrue("قيم خارج ٠..١ في الخريطة: $bad", bad.isEmpty())
    }

    private fun pngSize(file: File): Pair<Int, Int> {
        val bytes = file.readBytes()
        require(bytes.size > 24 && bytes[1].toInt() == 'P'.toInt()) { "${file.name} مش png" }
        fun int(at: Int) = ((bytes[at].toInt() and 0xFF) shl 24) or
            ((bytes[at + 1].toInt() and 0xFF) shl 16) or
            ((bytes[at + 2].toInt() and 0xFF) shl 8) or
            (bytes[at + 3].toInt() and 0xFF)
        return int(16) to int(20)
    }

    private fun webpSize(file: File): Pair<Int, Int> {
        val bytes = file.readBytes()
        require(bytes.size > 30) { "${file.name} قصير" }
        val tag = String(bytes, 12, 4, Charsets.US_ASCII)
        if (tag == "VP8X") {
            fun u24(at: Int) = (bytes[at].toInt() and 0xFF) or
                ((bytes[at + 1].toInt() and 0xFF) shl 8) or
                ((bytes[at + 2].toInt() and 0xFF) shl 16)
            return (u24(24) + 1) to (u24(27) + 1)
        }
        if (tag == "VP8 ") {
            val w = ((bytes[26].toInt() and 0xFF) or ((bytes[27].toInt() and 0xFF) shl 8)) and 0x3FFF
            val h = ((bytes[28].toInt() and 0xFF) or ((bytes[29].toInt() and 0xFF) shl 8)) and 0x3FFF
            return w to h
        }
        throw AssertionError("${file.name}: صيغة webp مش معروفة ($tag)")
    }
}
