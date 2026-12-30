package com.gprayer.app

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.util.zip.GZIPInputStream

/**
 * SPEC (محمد، ٢٩ ديسمبر): مصدر واحد لتقسيم الصفحات.
 *
 * `mushaf_lines` (الوضع النصي) و`ayah-rects` (الوضع الصوري) لازم يحطوا كل آية على نفس
 * الصفحة — قبل كده ٥٦ آية كان رقمها في النص على صفحة غير اللي الخريطة بتقولها.
 */
class MushafLinesMatchRectMapTest {

    private fun text(file: File): String =
        if (file.name.endsWith(".gz")) {
            GZIPInputStream(file.inputStream()).bufferedReader().use { it.readText() }
        } else {
            file.readText()
        }

    private fun rectPageOf(): Map<String, Int> {
        val json = text(File("src/main/assets/mushaf/ayah-rects.json"))
        val pagesBlock = json.substring(json.indexOf("\"pages\""))
        val out = HashMap<String, Int>()
        var current = 0
        val pageKey = Regex("\"(\\d{1,3})\"\\s*:\\s*\\{")
        val verseKey = Regex("\"(\\d{1,3}:\\d{1,3})\"\\s*:")
        var i = 0
        while (i < pagesBlock.length) {
            val pm = pageKey.find(pagesBlock, i)
            val vm = verseKey.find(pagesBlock, i)
            if (vm == null) break
            if (pm != null && pm.range.first < vm.range.first) {
                current = pm.groupValues[1].toInt()
                i = pm.range.last + 1
                continue
            }
            out[vm.groupValues[1]] = current
            i = vm.range.last + 1
        }
        return out
    }

    /** page of the segment that carries a verse's number — that is the verse's page. */
    private fun linesPageOf(): Map<String, Int> {
        val json = text(File("src/main/assets/content/mushaf_lines.json.gz"))
        val out = HashMap<String, Int>()
        var page = 0
        val pageStart = Regex("\"pages\"\\s*:\\s*\\[")
        val pageBreak = Regex("]\\s*,\\s*\\[")
        var i = (pageStart.find(json)?.range?.last ?: 0) + 1
        // keep it simple and structural: walk every segment and count page arrays
        val seg = Regex("\\[\"(\\d{1,3}:\\d{1,3})\"\\s*,\\s*\"(?:[^\"\\\\]|\\\\.)*\"\\s*,\\s*\"([^\"]*)\"\\s*]")
        var depth = 0
        var pos = i
        page = 1
        while (pos < json.length) {
            val nextSeg = seg.find(json, pos)
            val nextPage = pageBreak.find(json, pos)
            if (nextSeg == null) break
            if (nextPage != null && nextPage.range.first < nextSeg.range.first) {
                page++
                pos = nextPage.range.last + 1
                continue
            }
            if (nextSeg.groupValues[2].isNotBlank()) out[nextSeg.groupValues[1]] = page
            pos = nextSeg.range.last + 1
        }
        return out
    }

    @Test
    fun everyVerseSitsOnTheSamePageInBothSources() {
        val rects = rectPageOf()
        val lines = linesPageOf()
        assertEquals("آيات الخريطة", 6236, rects.size)
        assertEquals("آيات النص", 6236, lines.size)
        val mismatch = rects.keys.filter { lines[it] != null && lines[it] != rects[it] }
            .map { "$it: نص ${lines[it]} ≠ خريطة ${rects[it]}" }
        assertTrue("آيات على صفحات مختلفة (${mismatch.size}): ${mismatch.take(10)}", mismatch.isEmpty())
    }
}
