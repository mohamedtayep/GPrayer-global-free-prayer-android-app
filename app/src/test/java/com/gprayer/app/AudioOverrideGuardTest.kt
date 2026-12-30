package com.gprayer.app

import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import org.tukaani.xz.XZInputStream

/**
 * SPEC (محمد، ٢٩ ديسمبر — بعد ما رابط الغامدي ٥٦ طلع سورة الممتحنة ورابط الحذيفي ٣٧ طلع
 * بيبدأ من آية ٧٥): أي رابط صوت بديل لازم يعدي فحص قبل الاستخدام، والتطبيق مايستخدمش
 * رابط مالوش سجل فحص ناجح.
 *
 * الاختبار ده بيحرس السجل نفسه:
 *  ١) كل مدخل فيه الرابط والمدة ونتيجتين: المدة معقولة، وأول/آخر آية متطابقة مع النص.
 *  ٢) `ok` = (duration_ok && text_ok) — مفيش مدخل «نصه مش متحقق» بس شغال.
 *  ٣) المدة المسجلة في نطاق السورة، والنطاق محسوب من الباك نفسه (وسيط كل القراء × ٠٫٥٥–١٫٨).
 *     المدة لوحدها مش بتمسك سورة غلط (ملف ٣٧ كان ٠٫٧٠ من الوسيط)، عشان كده البند (٢) أساسي.
 *  ٤) مفيش مدخل لسورة معلّمة «غير متاحة» في audio_missing، ومفيش أثر لـtvquran.
 */
class AudioOverrideGuardTest {

    private val content = File("src/main/assets/content")
    private val overrides = File(content, "audio_overrides.json").readText()
    private val missingText = File(content, "audio_missing.json").readText()

    /** (كود القارئ، السورة، الحقول) — الكائنات مسطّحة، فالـregex بيمشي. */
    private fun entries(): List<Triple<String, Int, Map<String, String>>> {
        val out = ArrayList<Triple<String, Int, Map<String, String>>>()
        val reciterBlock = Regex("\"([a-z0-9-]+)\"\\s*:\\s*\\{(.*?)\\n  \\}", RegexOption.DOT_MATCHES_ALL)
        for (block in reciterBlock.findAll(overrides)) {
            val code = block.groupValues[1]
            val body = block.groupValues[2]
            for (item in Regex("\"(\\d{1,3})\"\\s*:\\s*\\{(.*?)\\}", RegexOption.DOT_MATCHES_ALL).findAll(body)) {
                val surah = item.groupValues[1].toInt()
                val fields = HashMap<String, String>()
                Regex("\"([a-z_]+)\"\\s*:\\s*(\"([^\"]*)\"|true|false|null|\\d+)").findAll(item.groupValues[2]).forEach { f ->
                    fields[f.groupValues[1]] = f.groupValues[3].ifEmpty { f.groupValues[2] }
                }
                out.add(Triple(code, surah, fields))
            }
        }
        return out
    }

    @Test
    fun everyOverrideCarriesACompleteCheckRecord() {
        val list = entries()
        assertTrue("سجل الـoverride اتفشل في التحليل", list.isNotEmpty())
        val bad = ArrayList<String>()
        for ((code, surah, f) in list) {
            val where = "$code $surah"
            for (key in listOf("url", "duration_ms", "duration_ok", "text_ok", "ok", "checked")) {
                if (f[key].isNullOrBlank()) bad.add("$where: ناقص $key")
            }
            val durationOk = f["duration_ok"] == "true"
            val textOk = f["text_ok"] == "true"
            val ok = f["ok"] == "true"
            if (ok != (durationOk && textOk)) bad.add("$where: ok=$ok مش (المدة=$durationOk && النص=$textOk)")
            if (!f["url"].orEmpty().startsWith("https://")) bad.add("$where: رابط مش https")
        }
        assertTrue("سجلات فحص ناقصة (${bad.size}): ${bad.take(10)}", bad.isEmpty())
    }

    @Test
    fun aUsedOverrideIsInsideItsSurahDurationBand() {
        val pack = File(content, "ayah_timings.json.xz")
        val json = XZInputStream(pack.inputStream()).use { it.readBytes().toString(Charsets.UTF_8) }
        val bad = ArrayList<String>()
        for ((code, surah, f) in entries()) {
            if (f["ok"] != "true") continue
            val measured = f["duration_ms"]!!.toLong()
            val rows = Regex("\"$surah\":\\[\\[(.*?)\\]\\]", RegexOption.DOT_MATCHES_ALL)
                .findAll(json).map { it.groupValues[1] }.toList()
            if (rows.isEmpty()) { bad.add("$code $surah: مفيش توقيتات للسورة في الباك"); continue }
            val durations = rows.mapNotNull { r ->
                Regex("\\[\\d+,(\\d+),(\\d+)\\]").findAll(r).lastOrNull()?.groupValues?.get(2)?.toLongOrNull()
            }.sorted()
            if (durations.isEmpty()) { bad.add("$code $surah: مقدرتش أقرا مدد السورة"); continue }
            val median = durations[durations.size / 2]
            if (measured < median * 0.55 || measured > median * 1.8) {
                bad.add("$code $surah: ${measured / 1000} ث بعيد عن وسيط ${median / 1000} ث")
            }
        }
        assertTrue("مدد خارج نطاق السورة (${bad.size}): ${bad.take(10)}", bad.isEmpty())
    }

    @Test
    fun noOverrideForASurahTheAppCallsUnavailable() {
        val bad = ArrayList<String>()
        for ((code, surah, f) in entries()) {
            if (f["ok"] != "true") continue
            val block = Regex("\"$code\"\\s*:\\s*\\{[^{}]*\"missing\"\\s*:\\s*\\[([^\\]]*)\\]", RegexOption.DOT_MATCHES_ALL)
                .find(missingText)?.groupValues?.get(1) ?: continue
            if (surah in block.split(',').mapNotNull { it.trim().toIntOrNull() }) {
                bad.add("$code $surah: متحقق وشغال بس معلّم «غير متاحة»")
            }
        }
        assertTrue("تعارض بين السجل وقائمة غير المتاح (${bad.size}): $bad", bad.isEmpty())
    }

    @Test
    fun theWrongSurahSourceIsGoneForGood() {
        // الاسم ممكن ييجي في الـnotes كتاريخ (إزاي اتشال)، المهم مفيش رابط شغال منه
        val tvquranUrls = Regex("""url"\s*:\s*"[^"]*tvquran""").findAll(overrides).count()
        assertTrue("رابط tvquran لسه شغال (سورة الممتحنة بدل الواقعة)", tvquranUrls == 0)
        // الاسم في الـnotes_ar شرح، المهم مفيش بلوك روابط ليه
        val reciterSection = overrides.substringAfter("\"reciters\"").substringBefore("\"notes_ar\"")
        assertTrue("الغامدي لسه له override", !reciterSection.contains("khalid-ghamdi"))
        val ghamdi = Regex("\"khalid-ghamdi\"\\s*:\\s*\\{[^{}]*\"missing\"\\s*:\\s*\\[([^\\]]*)\\]", RegexOption.DOT_MATCHES_ALL)
            .find(missingText)?.groupValues?.get(1)
        assertTrue("الغامدي مش معلّم في audio_missing", ghamdi != null)
        val list = ghamdi!!.split(',').mapNotNull { it.trim().toIntOrNull() }
        assertTrue("الغامدي المفروض ١٢ سورة غير متاحة بدل ${list.size}: $list", list.size == 12 && 56 in list)
    }
}
