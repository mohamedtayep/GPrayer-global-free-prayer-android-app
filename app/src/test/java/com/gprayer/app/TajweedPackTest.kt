package com.gprayer.app

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.gprayer.app.core.TajweedPack
import com.gprayer.app.core.TajweedRules
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File

/**
 * SPEC: tajweed pack — the data is generated on this app's own text, so the test checks the
 * counts the pack declares and, ayah by ayah, that every span lands inside its verse.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33])
class TajweedPackTest {

    private fun resource(name: String): File {
        val out = File.createTempFile("tajweed-", "-$name")
        javaClass.classLoader!!.getResourceAsStream("tajweed/$name")!!.use { input ->
            out.outputStream().use { output -> input.copyTo(output) }
        }
        return out
    }

    @Test
    fun thePackOpensWithTheDeclaredCounts() {
        val pack = TajweedPack.open(resource("tajweed_hafs.bin.xz"))
        assertNotNull("the pack did not open", pack)
        pack!!
        assertEquals("ayah count", 6235, pack.ayahCount)
        assertEquals("span count", 178618, pack.spanCount)
        assertEquals("rule count", 185, pack.ruleIds.size)
        assertEquals("corpus version", "0.5.0", pack.corpusVersion)
        assertEquals("riwayah", "hafs-an-asim", pack.riwayah)
    }

    @Test
    fun everySpanLandsInsideItsVerse() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val pack = TajweedPack.open(resource("tajweed_hafs.bin.xz"))!!
        var checked = 0
        var outOfRange = 0
        for (surah in 1..114) {
            // The pack is measured against the Uthmani text the reader shows, not the
            // "simple" text search uses — mixing them is exactly what breaks offsets.
            val verses = com.gprayer.app.core.QuranDisplay.surah(context, surah)
            for ((index, text) in verses.withIndex()) {
                val ayah = index + 1
                val length = text.codePointCount(0, text.length)
                for (span in pack.spans(surah, ayah)) {
                    checked++
                    if (span.start < 0 || span.end > length || span.start >= span.end) outOfRange++
                    if (span.focusStart < span.start || span.focusEnd > span.end || span.focusStart >= span.focusEnd) outOfRange++
                    if (span.ruleId.isEmpty()) outOfRange++
                }
            }
        }
        assertEquals("the pack has spans the text cannot hold", 0, outOfRange)
        assertEquals("span total does not match what the pack declares", 178618, checked)
    }

    @Test
    fun theOneAyahWithoutRulingsIsDeclaredEmpty() {
        val pack = TajweedPack.open(resource("tajweed_hafs.bin.xz"))!!
        assertTrue("20:1 must have no rulings", pack.spans(20, 1).isEmpty())
        assertTrue("1:1 must have rulings", pack.spans(1, 1).isNotEmpty())
    }

    @Test
    fun theRulesCarryArabicExplanations() {
        val rules = TajweedRules.load(resource("tajweed_rules.json.xz"))
        assertEquals("rule explanations", 185, rules.size)
        val sample = rules.values.firstOrNull { it.isNotBlank() }
        assertNotNull("no Arabic explanation was loaded", sample)
    }
}
