package com.gprayer.app

import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * قرار محمد (٣٠ ديسمبر): نص فيه محدد تنسيق غلط بيوقّع الشاشة وقت بناء النص (التركي كان بيعمل
 * كده: `%2$. ayet`). الاختبار ده بيمنع التكرار:
 *
 *  ١) أي `%` في نص فيه وسائط لازم تكون `%%` أو محدد صالح (`%1$s`, `%2$d`, `%3$.2f`…).
 *  ٢) نفس المفاتيح لازم يكون عندها نفس وسائط التنسيق (الرقم والنوع) في كل اللغات،
 *     عشان `getString(id, a, b)` ما يرميش استثناء في لغة معينة.
 */
class StringFormatTest {

    private val resDir = File("src/main/res")
    private val entry = Regex("<string name=\"([^\"]+)\"[^>]*>(.*?)</string>", RegexOption.DOT_MATCHES_ALL)
    // الوسيط ممكن يكون مرقّم (%1$s) أو غير مرقّم (%s) — الاتنين صالحين في Android.
    private val spec = Regex("%(\\d+\\$)?[-#+ 0,(]*\\d*(\\.\\d+)?([a-zA-Z])")

    private fun strings(file: File): Map<String, String> {
        val text = file.readText()
        return entry.findAll(text).associate { it.groupValues[1] to it.groupValues[2] }
    }

    /** كل `%` لازم تكون جزء من محدد صالح أو `%%`؛ وبيرجّع (رقم الوسيط، نوع التحويل). */
    private fun specifiers(value: String, problems: MutableList<String>, where: String): List<String> {
        val found = ArrayList<String>()
        var i = 0
        while (i < value.length) {
            val c = value[i]
            if (c != '%') { i++; continue }
            if (i + 1 < value.length && value[i + 1] == '%') { i += 2; continue }
            val m = spec.matchAt(value, i)
            if (m == null) {
                problems.add("$where: lone '%' at ${value.substring(i, minOf(value.length, i + 8))}")
                i++
                continue
            }
            found.add(m.groupValues[1] + ":" + m.groupValues[3])
            i = m.range.last + 1
        }
        return found
    }

    @Test
    fun everyLocaleKeepsTheSameFormatSpecifiers() {
        val baseFile = File(resDir, "values/strings.xml")
        assertTrue("values/strings.xml not found at ${baseFile.absolutePath}", baseFile.exists())
        val base = strings(baseFile)
        val problems = ArrayList<String>()

        // ١) النصوص اللي ليها وسائط في اللغة الافتراضية: كل `%` فيها لازم تكون صالحة.
        for ((key, value) in base) {
            val specs = specifiers(value, problems, "values/$key")
            if (specs.isEmpty()) continue
            for (dir in localeDirs()) {
                val file = File(dir, "strings.xml")
                val map = strings(file)
                val localized = map[key] ?: continue
                val localizedSpecs = specifiers(localized, problems, "${dir.name}/$key")
                if (localizedSpecs.sorted() != specs.sorted()) {
                    problems.add(
                        "${dir.name}/$key: specifiers $localizedSpecs != base $specs"
                    )
                }
            }
        }

        // ٢) أي نص (حتى بدون وسائط في الأساس) فيه `%N$.` مكسور = خطأ.
        for (dir in localeDirs()) {
            for ((key, value) in strings(File(dir, "strings.xml"))) {
                if (value.contains("%.") || Regex("%\\d+\\$\\.").containsMatchIn(value)) {
                    problems.add("${dir.name}/$key: broken specifier in \"$value\"")
                }
            }
        }

        assertTrue(problems.joinToString("\n"), problems.isEmpty())
    }

    /** مجلدات اللغات اللي فيها strings.xml فعلاً (values-night مثلاً مالوش ملف نصوص). */
    private fun localeDirs(): List<File> =
        resDir.listFiles()
            ?.filter { it.isDirectory && it.name.startsWith("values-") && File(it, "strings.xml").exists() }
            ?.sortedBy { it.name }
            ?: emptyList()
}
