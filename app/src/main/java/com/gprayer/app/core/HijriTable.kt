package com.gprayer.app.core

import java.time.LocalDate

/**
 * Umm al-Qura (Hijrah-umalqura) calendar, table driven.
 *
 * The month lengths for 1400–1500 AH were generated once from the JDK's own
 * islamic-umalqura chronology and stored as a bit string (1 = 30 days, 0 = 29 days),
 * so the app converts dates offline on every Android version without needing the
 * platform's Hijrah classes (which only exist from API 26).
 */
object HijriTable {

    /** 1 Muharram 1400 AH = 1979-11-21. */
    private const val BASE_EPOCH_DAY = 3611L
    private const val MONTH_COUNT = 1212
    private const val FIRST_YEAR = 1400

    private const val BITS_HEX =
        "a55d25e92ec96d4ae996b4aba93d49da4db2ab94baa5b52ba95b2ab5555c4bd23d91da95b4ab5a56d2b693b49b6556a9754b6a56caad555b" +
        "29b92ba95d4ada55aaab595749764baa5b52b6a56e4db25b52b6a5ad2ae92f49764b6a56acad655d49da4dd16d955aa5b52da95b4ad5956ca6e4aea4" +
        "f52b6956aaab54bd25d92ea96d4ada95b4aba55b29b54d6a97547693749b5556aa6b52b"

    private val monthStarts: LongArray by lazy {
        val hex = BITS_HEX.padStart(MONTH_COUNT / 4, '0')
        val starts = LongArray(MONTH_COUNT + 1)
        var day = BASE_EPOCH_DAY
        var monthIndex = 0
        starts[0] = day
        for (c in hex) {
            val nibble = Character.digit(c, 16)
            for (bit in 3 downTo 0) {
                if (monthIndex >= MONTH_COUNT) break
                val length = if ((nibble shr bit) and 1 == 1) 30 else 29
                day += length
                monthIndex++
                starts[monthIndex] = day
            }
        }
        starts
    }

    private fun inRange(epochDay: Long): Boolean =
        epochDay >= monthStarts[0] && epochDay < monthStarts[MONTH_COUNT]

    fun isSupported(date: LocalDate): Boolean = inRange(date.toEpochDay())

    /**
     * The Hijri date, or null outside the table's years. The tabular estimate is not a date a
     * screen may show: it reads as fact and is wrong, so the caller prints a dash instead.
     */
    fun toHijriOrNull(date: LocalDate): Triple<Int, Int, Int>? =
        if (!isSupported(date)) null else toHijri(date)

    /** Returns (year, month 1..12, day) for a Gregorian date. */
    fun toHijri(date: LocalDate): Triple<Int, Int, Int> {
        val epoch = date.toEpochDay()
        val starts = monthStarts
        if (!inRange(epoch)) {
            // Outside the table: fall back to a tabular estimate so the UI still shows something sane.
            val approxYear = 1400 + ((epoch - BASE_EPOCH_DAY) / 354.367).toInt()
            return Triple(approxYear, 1, 1)
        }
        var lo = 0
        var hi = MONTH_COUNT - 1
        while (lo < hi) {
            val mid = (lo + hi + 1) / 2
            if (starts[mid] <= epoch) lo = mid else hi = mid - 1
        }
        val year = FIRST_YEAR + lo / 12
        val month = lo % 12 + 1
        val day = (epoch - starts[lo]).toInt() + 1
        return Triple(year, month, day)
    }

    fun toGregorian(hijriYear: Int, hijriMonth: Int, hijriDay: Int): LocalDate? {
        // SPEC: the fields are typed by hand, so impossible input is rejected instead of rolling
        // into a neighbouring month (month 13 became next Muharram, day 0 the previous month).
        if (hijriMonth !in 1..12) return null
        val index = (hijriYear - FIRST_YEAR) * 12 + (hijriMonth - 1)
        if (index < 0 || index >= MONTH_COUNT) return null
        val start = monthStarts[index]
        val length = if (index + 1 < MONTH_COUNT) (monthStarts[index + 1] - start) else 30
        if (hijriDay < 1 || hijriDay > length) return null
        return LocalDate.ofEpochDay(start + hijriDay - 1)
    }

}
