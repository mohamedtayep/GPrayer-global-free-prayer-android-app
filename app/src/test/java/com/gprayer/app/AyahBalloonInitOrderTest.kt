package com.gprayer.app

import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * عيب محمد (٣٠ ديسمبر): `NullPointerException` برسالة
 * `Attempt to invoke interface method 'java.util.Map.put(...)' on a null object reference`
 * أول ما القارئ المصور يفتح. أول فريم في crash.log:
 *
 *   at com.gprayer.app.ui.AyahBalloon.cell(AyahBalloon.kt:325)
 *   at com.gprayer.app.ui.AyahBalloon.buildBalloon(AyahBalloon.kt:253)
 *   at com.gprayer.app.ui.AyahBalloon.<init>(AyahBalloon.kt:172)
 *   at com.gprayer.app.ui.MushafReaderActivity.buildReader(MushafReaderActivity.kt:251)
 *
 * السبب: البالونة بتكتب في خرائطها من `buildBalloon()`/`buildCard()` اللي بيتنادوا من `init`،
 * وخرائط زي `cellByIndex` معرّفة **بعد** الـinit في الملف. Kotlin بينفّذ الـinit بترتيب الكتابة،
 * فالحقل لسه null وقت البناء — والـ`put` بيرمي الـNPE ده بالحرف.
 *
 * التست بيحرس الترتيب نفسه على الملف الحقيقي: أي خريطة البالونة بتكتب فيها وهي بتتبني لازم تكون
 * معرّفة قبل الـinit. بيشتغل على JVM عادي، من غير Android ولا Robolectric.
 */
class AyahBalloonInitOrderTest {

    private val source: List<String> = readSource()

    private fun readSource(): List<String> {
        // يسمح للـCI إنه يشغّل نفس التست على نسخة ما قبل الإصلاح (-DayahBalloonSource=…)
        System.getProperty("ayahBalloonSource")?.let { path ->
            val f = File(path)
            if (f.isFile) return f.readLines()
        }
        val rel = "src/main/java/com/gprayer/app/ui/AyahBalloon.kt"
        val roots = listOf(File("."), File("app"), File(".."), File("../.."), File("../../.."))
        for (root in roots) {
            val f = File(root, rel)
            if (f.isFile) return f.readLines()
        }
        throw AssertionError("AyahBalloon.kt was not found from " + File(".").absolutePath)
    }

    private fun lineOf(prefix: String): Int =
        source.indexOfFirst { it.trimStart().startsWith(prefix) }

    @Test
    fun everyMapTheBalloonWritesIsDeclaredBeforeTheInitThatBuildsIt() {
        val init = lineOf("init {")
        assertTrue("the init block was not found in AyahBalloon.kt", init >= 0)

        val writtenWhileBuilding = listOf(
            "private val cellByIndex",
            "private val sectionBody",
            "private val sectionChevron",
            "private val iconByIndex"
        )

        val late = writtenWhileBuilding
            .map { it to lineOf(it) }
            .filter { (_, at) -> at < 0 || at > init }
            .map { (name, at) ->
                if (at < 0) "$name is not declared at all"
                else "$name is declared at line ${at + 1}, after the init block at line ${init + 1}"
            }

        if (late.isNotEmpty()) {
            throw AssertionError(
                "the balloon writes these maps while it is being built, but they are not " +
                    "initialised yet:\n  " + late.joinToString("\n  ")
            )
        }
    }
}
