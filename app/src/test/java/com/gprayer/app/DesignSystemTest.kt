package com.gprayer.app

import com.gprayer.app.core.Palette
import com.gprayer.app.core.Space
import com.gprayer.app.core.TextLevel
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Test

/**
 * المرحلة الأولى من 3.0.0 (البنود ١–٦): المقياس الواحد.
 *
 * تست عادي على JVM، من غير Android ولا Robolectric: بيحرس إن حجم الخط له ثلاث درجات بس،
 * وإن أي قيمة قديمة بتتقرب لواحدة منهم، وإن المسافات من المقياس، وإن كل معنى ليه لونه،
 * وإن درجات السطح في الوضعين متمايزة.
 */
class DesignSystemTest {

    private fun night() = Palette(
        0xFF071A20.toInt(), 0xFF0C242C.toInt(), 0xFF0C242C.toInt(), 0xFF1C3A44.toInt(),
        0xFFF6EFE1.toInt(), 0xFF8AA5AC.toInt(), 0xFF5CA3AC.toInt(), 0xFFE0BC77.toInt(),
        0xFF1C3A44.toInt(), 0xFF132F39.toInt(), night = true
    )

    private fun day() = Palette(
        0xFFFBF7EE.toInt(), 0xFFF1EADB.toInt(), 0xFFFFFFFF.toInt(), 0xFFE4DBC8.toInt(),
        0xFF1E2A2E.toInt(), 0xFF6C7B80.toInt(), 0xFF2F6F77.toInt(), 0xFF9A7B33.toInt(),
        0xFFE4DBC8.toInt(), 0xFFF6EEDF.toInt(), night = false
    )

    @Test
    fun theAppHasExactlyThreeTextLevels() {
        assertEquals("ثلاث درجات بس", 3, TextLevel.values().size)
        assertEquals(listOf(0.9f, 1f, 1.15f), TextLevel.steps)
    }

    @Test
    fun anyStoredScaleSnapsToTheNearestLevel() {
        assertEquals(TextLevel.SMALL, TextLevel.of(0.85f))
        assertEquals(TextLevel.NORMAL, TextLevel.of(1.05f))
        assertEquals(TextLevel.LARGE, TextLevel.of(1.4f))
    }

    @Test
    fun spacingOnlyTakesValuesFromTheScale() {
        assertEquals(12f, Space.snap(13f))
        assertEquals(8f, Space.snap(7.5f))
        assertEquals(24f, Space.snap(21f))
    }

    @Test
    fun everyMeaningHasItsOwnColour() {
        for (p in listOf(night(), day())) {
            val meanings = setOf(p.meaningAction, p.meaningGood, p.meaningWarn, p.meaningBad)
            assertEquals("كل معنى ليه لون لوحده", 4, meanings.size)
        }
    }

    @Test
    fun theSurfacesAreDistinctInBothThemes() {
        for (p in listOf(night(), day())) {
            assertNotEquals(p.surface1, p.surface2)
            assertNotEquals(p.surface2, p.surface3)
        }
    }
}
