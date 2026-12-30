package com.gprayer.app

import com.gprayer.app.core.HijriTable
import com.gprayer.app.notify.OccasionScheduler
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.time.LocalDate

/**
 * SPEC: the occasions are computed on the phone from the Hijri table, so the test walks real
 * dates: a day inside Ramadan is Ramadan, and a day in another month is not.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33])
class OccasionTest {

    private fun dateFor(hijriMonth: Int, hijriDay: Int): LocalDate {
        var probe = LocalDate.of(2026, 1, 1)
        repeat(800) {
            val (_, month, day) = HijriTable.toHijri(probe)
            if (month == hijriMonth && day == hijriDay) return probe
            probe = probe.plusDays(1)
        }
        throw AssertionError("no date found for $hijriMonth/$hijriDay")
    }

    @Test
    fun everyOccasionMatchesItsOwnHijriDay() {
        for (occasion in OccasionScheduler.ALL) {
            val (month, day) = OccasionScheduler.dateOf(occasion) ?: continue
            val date = dateFor(month, day)
            assertTrue("$occasion is not recognised on $date", OccasionScheduler.isToday(occasion, date))
        }
    }

    @Test
    fun anOrdinaryDayIsNoOccasion() {
        val ramadan = dateFor(9, 1)
        val other = ramadan.plusDays(40)
        assertFalse("a day outside Ramadan was flagged", OccasionScheduler.isToday(OccasionScheduler.RAMADAN, other))
    }
}
