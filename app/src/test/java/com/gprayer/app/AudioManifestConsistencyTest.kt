package com.gprayer.app

import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * SPEC (فريق التوقيتات، ٢٩ ديسمبر): الصوت والتوقيتات لازم يكونوا من **نفس نسخة القارئ**.
 *
 * التطبيق بينزّل من `base` (QuranAudio.url)، والتوقيتات في `ayah_timings.json` مبنية على
 * `recitation_code`. لو الاتنين مختلفين، التظليل بيزحف على الصوت. الاختبار ده بيمنع أي
 * اختلاف جديد، وبيسمح بالاستثناء بس لو مكتوب في `notes` أو `timings_note_ar`.
 *
 * التحليل بـregex مش org.json: الـstub بتاع أندرويد بيرجّع null جوه اختبارات JVM.
 */
class AudioManifestConsistencyTest {

    private val manifest = File("src/main/assets/content/audio_manifest.json")

    /** كل قارئ = البلوك اللي بيبدأ بـ"code":، والحقول بتتقري منه بـregex. */
    private fun reciters(): List<Map<String, String>> {
        val text = manifest.readText()
        val body = text.substring(text.indexOf("\"reciters\""))
        val chunks = body.split(Regex("\\{\\s*\"code\"\\s*:")).drop(1)
        return chunks.map { chunk -> fields(chunk.take(1500)) }
    }

    private fun fields(chunk: String): Map<String, String> {
        val map = HashMap<String, String>()
        Regex("\"([a-z_]+)\"\\s*:\\s*\"([^\"]*)\"").findAll(chunk).forEach {
            map[it.groupValues[1]] = it.groupValues[2]
        }
        return map
    }

    @Test
    fun everyReciterDownloadsTheSameVersionItsTimingsWereBuiltOn() {
        val list = reciters()
        assertTrue("المانيفست اتفشل في التحليل", list.size > 100)
        val bad = ArrayList<String>()
        for (r in list) {
            val code = r["recitation_code"] ?: continue
            val base = r["base"] ?: continue
            val want = Regex("/r(\\d+)/?$").find(code)?.groupValues?.get(1) ?: continue
            val have = Regex("/r(\\d+)/?$").find(base)?.groupValues?.get(1) ?: continue
            if (want == have) continue
            val note = (r["timings_note_ar"] ?: "") + (r["base_fix_note_ar"] ?: "") + (r["notes"] ?: "")
            if (note.isNotBlank()) continue
            bad.add("${r["code"]}: base r$have ≠ توقيتات r$want")
        }
        assertTrue("قارئ بينزّل نسخة والتوقيتات على نسخة تانية (${bad.size}): ${bad.take(10)}", bad.isEmpty())
    }
}
