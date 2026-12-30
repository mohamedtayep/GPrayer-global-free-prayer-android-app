package com.gprayer.app

import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * SPEC (محمد، ٢٩ ديسمبر): أي مفتاح نص الكود بيقراه لازم يكون موجود في اللغة الافتراضية
 * (العربي)، وإلا أي لغة تانية بترجع `Resources.NotFoundException` — وده نفس نوع عيب
 * السواحيلية اللي كسر التطبيق.
 *
 * وكمان: أي نص في لغة تانية لازم يكون له أصل في الافتراضي (مفيش مفتاح يتيم)، ومحدش
 * بيستخدم وسائط تنسيق مختلفة عن الأصل.
 */
class StringKeysTest {

    private val res = File("src/main/res")
    private val src = File("src/main/java")

    private fun keysIn(file: File): Set<String> {
        if (!file.exists()) return emptySet()
        val text = file.readText()
        return Regex("<string\\s+name=\"([^\"]+)\"").findAll(text).map { it.groupValues[1] }.toSet()
    }

    /** كل مفاتيح اللغة الافتراضية — من كل ملفات values/ مش ملفين بس. */
    private fun defaultKeys(): Set<String> {
        val dir = File(res, "values")
        return dir.listFiles()?.filter { it.extension == "xml" }?.flatMap { keysIn(it) }?.toSet() ?: emptySet()
    }

    private fun codeKeys(): Set<String> {
        val out = HashSet<String>()
        src.walkTopDown().filter { it.extension == "kt" || it.extension == "java" }.forEach { file ->
            Regex("R\\.string\\.([A-Za-z0-9_]+)").findAll(file.readText()).forEach { out.add(it.groupValues[1]) }
        }
        return out
    }

    @Test
    fun everyKeyTheCodeReadsExistsInTheDefaultLanguage() {
        val missing = codeKeys() - defaultKeys()
        assertTrue("مفاتيح بيقراها الكود ومش موجودة في العربي (${missing.size}): ${missing.take(20)}", missing.isEmpty())
    }

    @Test
    fun noLocaleHasAKeyTheDefaultLacks() {
        val default = defaultKeys()
        val orphans = ArrayList<String>()
        res.listFiles()?.filter { it.isDirectory && it.name.startsWith("values-") && it.name != "values-night" }?.forEach { dir ->
            (dir.listFiles()?.filter { it.extension == "xml" }?.flatMap { keysIn(it) } ?: emptyList())
                .filter { it !in default }
                .forEach { orphans.add("${dir.name}/$it") }
        }
        assertTrue("مفاتيح يتيمة في لغات (${orphans.size}): ${orphans.take(20)}", orphans.isEmpty())
    }

    @Test
    fun formatSpecifiersMatchTheDefaultInEveryLanguage() {
        val spec = Regex("%(?:\\d+\\$)?[sdfxXegc]")
        fun specs(text: String): List<String> = spec.findAll(text).map { m ->
            // الوسائط غير المرقّمة بتتحسب بالترتيب، فبنوحّدها لشكل واحد للمقارنة
            m.value.replace(Regex("^%\\d+\\$"), "%")
        }.sorted().toList()

        val defaultText = File(res, "values").listFiles()!!
            .filter { it.extension == "xml" }.joinToString("\n") { it.readText() }
        val defaults = HashMap<String, List<String>>()
        Regex("<string\\s+name=\"([^\"]+)\"[^>]*>(.*?)</string>", RegexOption.DOT_MATCHES_ALL)
            .findAll(defaultText).forEach { defaults[it.groupValues[1]] = specs(it.groupValues[2]) }

        val bad = ArrayList<String>()
        res.listFiles()?.filter { it.isDirectory && it.name.startsWith("values-") && it.name != "values-night" }?.forEach { dir ->
            (dir.listFiles()?.filter { it.extension == "xml" }?.map { it.name } ?: emptyList()).forEach { name ->
                val file = File(dir, name)
                if (!file.exists()) return@forEach
                Regex("<string\\s+name=\"([^\"]+)\"[^>]*>(.*?)</string>", RegexOption.DOT_MATCHES_ALL)
                    .findAll(file.readText()).forEach { m ->
                        val key = m.groupValues[1]
                        val want = defaults[key] ?: return@forEach
                        val got = specs(m.groupValues[2])
                        if (want != got) bad.add("${dir.name}/$key: $got ≠ $want")
                    }
            }
        }
        assertTrue("وسائط تنسيق مختلفة (${bad.size}): ${bad.take(10)}", bad.isEmpty())
    }
}
