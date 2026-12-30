package com.gprayer.app

import com.gprayer.app.core.HijriTable
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.time.LocalDate
import java.time.chrono.HijrahDate
import java.time.chrono.HijrahChronology

/**
 * جدول التقويم لازم يطابق أم القرى اللي في الـJDK يوم بيوم —
 * أي فرق عن Aladhan بعد كده يكون فرق طريقة (HJCoSA مقابل أم القرى)، مش خطأ حساب.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33])
class HijriCheckTest {

    @Test
    fun matchesTheJdkUmmAlQuraForTheTestedDates() {
        val dates = listOf(
            LocalDate.of(2026, 12, 24),
            LocalDate.of(2026, 1, 15),
            LocalDate.of(2026, 7, 1),
            LocalDate.of(2025, 3, 1),
            LocalDate.of(2024, 6, 10)
        )
        for (date in dates) {
            val jdk = HijrahDate.from(date)
            val ours = HijriTable.toHijri(date)
            assertEquals(
                "فرق في $date",
                Triple(jdk.get(java.time.temporal.ChronoField.YEAR), jdk.get(java.time.temporal.ChronoField.MONTH_OF_YEAR), jdk.get(java.time.temporal.ChronoField.DAY_OF_MONTH)),
                ours
            )
        }
    }
}
