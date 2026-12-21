package com.gprayer.app

import androidx.test.core.app.ApplicationProvider
import com.gprayer.app.core.Symbols
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * SPEC: no cell may draw an empty box. Every icon code the app uses must exist in the bundled
 * Material Symbols face, so this reads the face's own cmap instead of trusting the design.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33])
class SymbolIconsTest {

    @Test
    fun everySymbolHasAGlyphInTheBundledFace() {
        val context = ApplicationProvider.getApplicationContext<android.content.Context>()
        val codes = context.assets.open("fonts/MaterialSymbolsIcons.ttf").use { Font(it.readBytes()) }
        assertTrue("the face carries glyphs", codes.cmap.isNotEmpty())
        val missing = Symbols.ALL.filter { it !in codes.cmap }
        assertTrue(
            "codes with no glyph in the face: " + missing.joinToString { "0x%04X".format(it) },
            missing.isEmpty()
        )
    }

    /** Just enough of the TrueType format to read the unicode cmap (formats 4 and 12). */
    private class Font(val bytes: ByteArray) {
        val cmap = HashSet<Int>()

        init {
            val tables = u16(4)
            var cmapAt = -1
            for (i in 0 until tables) {
                val rec = 12 + i * 16
                val tag = String(bytes, rec, 4, Charsets.US_ASCII)
                if (tag == "cmap") cmapAt = i32(rec + 8)
            }
            require(cmapAt >= 0) { "the face has no cmap" }
            val subtables = u16(cmapAt + 2)
            for (i in 0 until subtables) {
                val rec = cmapAt + 4 + i * 8
                val platform = u16(rec)
                val at = cmapAt + i32(rec + 4)
                if (platform == 0 || platform == 3) read(at)
            }
        }

        private fun read(at: Int) {
            when (u16(at)) {
                4 -> {
                    val segX2 = u16(at + 6)
                    val endsAt = at + 14
                    val startsAt = endsAt + segX2 + 2
                    val deltasAt = startsAt + segX2
                    val rangesAt = deltasAt + segX2
                    for (i in 0 until segX2 / 2) {
                        val end = u16(endsAt + i * 2)
                        val start = u16(startsAt + i * 2)
                        val delta = u16(deltasAt + i * 2)
                        val rangeAt = rangesAt + i * 2
                        val range = u16(rangeAt)
                        for (c in start..end) {
                            if (c == 0xFFFF) continue
                            val glyph = if (range == 0) {
                                (c + delta) and 0xFFFF
                            } else {
                                val g = u16(rangeAt + range + (c - start) * 2)
                                if (g == 0) 0 else (g + delta) and 0xFFFF
                            }
                            if (glyph != 0) cmap.add(c)
                        }
                    }
                }
                12 -> {
                    val groups = i32(at + 12)
                    for (g in 0 until groups) {
                        val rec = at + 16 + g * 12
                        val start = i32(rec)
                        val end = i32(rec + 4)
                        for (c in start..end) cmap.add(c)
                    }
                }
            }
        }

        private fun u16(at: Int): Int =
            ((bytes[at].toInt() and 0xFF) shl 8) or (bytes[at + 1].toInt() and 0xFF)

        private fun i32(at: Int): Int =
            (u16(at) shl 16) or u16(at + 2)
    }
}
