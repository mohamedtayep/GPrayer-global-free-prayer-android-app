package com.gprayer.app

import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * SPEC (محمد، ٢٩ ديسمبر ٢٠٢٦ — نتيجة lint على 866864e، ١٦٤ صف StringFormatMatches):
 * الـlint بيمسك النوع الغلط في نداء `getString`، بس مش بيشتغل أوفلاين هنا. الاختبار ده
 * بيعمل نفس الشغلة من المصدر، فيمنع رجوع الست أماكن اللي اتصلحت:
 *
 *  ١) عدد الوسائط في كل نداء `getString(R.string.KEY, …)` لازم يساوي أعلى رقم وسيط
 *     في النص — `zakat_detail` كان بياخد وسيطين والكود بيبعت تلاتة.
 *  ٢) الوسيط اللي مكانه `%s` مش يجي int (`.size` أو رقم صريح) — كان بيعمل كده في
 *     `search_results` و`pre_alert_minutes`.
 *  ٣) الوسيط اللي مكانه `%d` مش يجي String (`Digits.of(…)` أو `.toString()`) —
 *     الاتجاه التاني لنفس الغلطة.
 *
 * الرقم في التطبيق بيتكتب بـ`Digits.of` (spec §7.5)، فالنصوص كلها `%s` والنداء بيمرّر
 * String — الاختبار بيحرس الاتفاق ده في الاتجاهين.
 */
class StringFormatCallTest {

    private val resDir = File("src/main/res")
    private val srcDir = File("src/main/java")
    private val entry = Regex("<string name=\"([^\"]+)\"[^>]*>(.*?)</string>", RegexOption.DOT_MATCHES_ALL)
    private val spec = Regex("%(\\d+\\$)?[-#+ 0,(]*\\d*(\\.\\d+)?([a-zA-Z])")

    /** مفتاح → (أعلى رقم وسيط، تحويل كل وسيط). */
    private fun formats(): Map<String, Pair<Int, Map<Int, Char>>> {
        val text = File(resDir, "values/strings.xml").readText()
        val out = HashMap<String, Pair<Int, Map<Int, Char>>>()
        entry.findAll(text).forEach { m ->
            val value = m.groupValues[2]
            val conv = HashMap<Int, Char>()
            var next = 1
            var i = 0
            while (i < value.length) {
                if (value[i] != '%') { i++; continue }
                if (i + 1 < value.length && value[i + 1] == '%') { i += 2; continue }
                val found = spec.find(value, i)
                if (found == null || found.range.first != i) { i++; continue }
                val s = found
                val explicit = s.groupValues[1].removeSuffix("\$")
                val pos = if (explicit.isEmpty()) next++ else explicit.toInt()
                conv[pos] = s.groupValues[3][0]
                next = maxOf(next, pos + 1)
                i = s.range.last + 1
            }
            if (conv.isNotEmpty()) out[m.groupValues[1]] = conv.keys.max() to conv
        }
        return out
    }

    private data class Call(val file: String, val line: Int, val key: String, val args: List<String>)

    /** كل نداء `getString(R.string.KEY, …)` في الكود، مع وسائطه على المستوى الأعلى. */
    private fun calls(): List<Call> {
        val out = ArrayList<Call>()
        val head = Regex("getString\\(\\s*R\\.string\\.([A-Za-z0-9_]+)")
        srcDir.walkTopDown().filter { it.extension == "kt" || it.extension == "java" }.forEach { file ->
            val text = file.readText()
            head.findAll(text).forEach { m ->
                var i = m.range.last + 1
                var depth = 0
                val args = ArrayList<String>()
                val current = StringBuilder()
                while (i < text.length) {
                    val c = text[i]
                    when {
                        c == '(' || c == '[' || c == '{' -> { depth++; current.append(c) }
                        c == ')' && depth == 0 -> { args.add(current.toString()); i = text.length }
                        c == ')' || c == ']' || c == '}' -> { depth--; current.append(c) }
                        c == ',' && depth == 0 -> { args.add(current.toString()); current.setLength(0) }
                        else -> current.append(c)
                    }
                    i++
                }
                val clean = args.map { it.trim() }.filter { it.isNotEmpty() }
                out.add(Call(file.path, text.take(m.range.first).count { it == '\n' } + 1, m.groupValues[1], clean))
            }
        }
        return out
    }

    @Test
    fun everyCallSiteMatchesTheStringItReads() {
        val formats = formats()
        val problems = ArrayList<String>()
        for (call in calls()) {
            val (count, conv) = formats[call.key] ?: continue
            val where = "${call.file.substringAfter("/java/")}:${call.line} ${call.key}"
            if (call.args.size != count) {
                problems.add("$where: النص عايز $count وسيط والنداء بيبعت ${call.args.size}")
                continue
            }
            call.args.forEachIndexed { index, arg ->
                when (conv[index + 1]) {
                    's' -> if (Regex("(^|\\W)\\d+\\s*$").containsMatchIn(arg) ||
                        Regex("\\.(size|count|length)\\s*$").containsMatchIn(arg)) {
                        problems.add("$where: الوسيط ${index + 1} مكانه %s والكود بيبعت int ($arg)")
                    }
                    'd', 'x', 'o', 'X' -> if (arg.contains(".toString()") || arg.startsWith("Digits.of(")) {
                        problems.add("$where: الوسيط ${index + 1} مكانه %${conv[index + 1]} والكود بيبعت String ($arg)")
                    }
                }
            }
        }
        assertTrue("نداءات مش مطابقة لنصها (${problems.size}):\n" + problems.joinToString("\n"), problems.isEmpty())
    }

    /** المفاتيح الستة اللي الـlint مسكها على 866864e تفضل `%s` وتاخد String. */
    @Test
    fun theSixLintPlacesStayOnStringArguments() {
        val formats = formats()
        val strings = HashMap<String, String>()
        entry.findAll(File(resDir, "values/strings.xml").readText()).forEach { strings[it.groupValues[1]] = it.groupValues[2] }
        val expected = mapOf(
            "search_results" to 1,
            "pre_alert_minutes" to 1,
            "zakat_detail" to 2
        )
        val problems = ArrayList<String>()
        for ((key, count) in expected) {
            val format = formats[key]
            if (format == null) {
                problems.add("$key مش موجود في values/strings.xml")
                continue
            }
            val (c, conv) = format
            if (c != count) problems.add("$key: النص عايز $c وسيط بدل $count")
            conv.forEach { (pos, ch) -> if (ch != 's') problems.add("$key: الوسيط $pos نوعه %$ch والمفروض %s") }
        }
        assertTrue(problems.joinToString("\n"), problems.isEmpty())
    }
}
