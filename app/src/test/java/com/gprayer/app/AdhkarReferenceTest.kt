package com.gprayer.app

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.gprayer.app.core.AdhkarAttribution
import com.gprayer.app.core.AdhkarRepository
import com.gprayer.app.core.Prefs
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * SPEC: the reference shown on a remembrance is the Hisn al-Muslim entry number, and only
 * where the build's own text matched the attribution table exactly.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33])
class AdhkarReferenceTest {

    private val context: Context get() = ApplicationProvider.getApplicationContext()

    @Test
    fun theTableMatchesTheExpectedShareOfRows() {
        Prefs.init(context)
        val matched = AdhkarAttribution.matchedRows(context)
        println("MATCHED=$matched")
        assertTrue("too few exact matches: $matched", matched >= 150)
    }

    @Test
    fun theFirstMorningRemembranceCarriesItsEntryNumber() {
        Prefs.init(context)
        val chapter = AdhkarRepository.chapter(context, AdhkarRepository.MORNING_EVENING)
        assertNotNull(chapter)
        val first = chapter!!.items.first()
        println("ROW=${first.row} REF=${AdhkarAttribution.hisnNumber(context, first.row)}")
        assertEquals(75, AdhkarAttribution.hisnNumber(context, first.row))
    }

    @Test
    fun rowsThatDidNotMatchGetNoNumber() {
        Prefs.init(context)
        val chapter = AdhkarRepository.chapter(context, AdhkarRepository.MORNING_EVENING)!!
        // Row 25 is the one the table marks unclear, so it must not carry a number.
        val unclear = chapter.items.firstOrNull { it.row == 25 }
        if (unclear != null) {
            assertEquals(null, AdhkarAttribution.hisnNumber(context, 25))
        }
    }
}
