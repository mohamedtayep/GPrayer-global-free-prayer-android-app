package com.gprayer.app.core

import android.content.Context
import com.gprayer.app.R
import java.time.Duration
import java.time.LocalDate
import java.time.ZonedDateTime
import java.time.format.DateTimeFormatter
import java.util.Locale

object Formats {

    /** The version the app shows: V001, V002 … while the manifest keeps 1.3.0 / code 7. */
    fun publicVersion(versionCode: Long): String = "V" + String.format(java.util.Locale.US, "%03d", versionCode)

    private val timeCache = HashMap<String, DateTimeFormatter>()

    /**
     * The languages whose clock is written 24 hours. A Russian or French screen reading
     * «5:12 م» is as wrong as an Arabic one reading «17:12».
     */
    private fun uses24Hour(context: Context): Boolean =
        LocaleHelper.tag() in setOf("ru", "fr", "es", "tr")

    private fun timePattern(context: Context): String =
        if (uses24Hour(context)) "HH:mm" else "h:mm a"

    private fun timeFormatter(locale: Locale, pattern: String): DateTimeFormatter =
        timeCache.getOrPut(locale.toLanguageTag() + "|" + pattern) {
            DateTimeFormatter.ofPattern(pattern, locale)
        }

    /** 5:12 ص / 5:12 AM / 17:12 */
    fun time(time: ZonedDateTime, context: Context): String =
        Digits.of(timeFormatter(LocaleHelper.numberLocale(context), timePattern(context)).format(time))

    /** Clock digits and the AM/PM marker, kept apart so the marker can be set smaller. */
    fun timeParts(context: Context, time: ZonedDateTime): Pair<String, String> {
        val locale = LocaleHelper.numberLocale(context)
        if (uses24Hour(context)) {
            return Digits.of(timeFormatter(locale, "HH:mm").format(time)) to ""
        }
        val digits = Digits.of(DateTimeFormatter.ofPattern("h:mm", locale).format(time))
        val suffix = DateTimeFormatter.ofPattern("a", locale).format(time)
        return digits to suffix
    }

    /** A clock hour in the app's own style: 9:00 م / 9:00 AM / 21:00. */
    fun clockHour(context: Context, hour: Int): String {
        val locale = LocaleHelper.numberLocale(context)
        val time = java.time.LocalTime.of(hour.coerceIn(0, 23), 0)
        return Digits.of(timeFormatter(locale, timePattern(context)).format(time))
    }

    /** True when this interface writes the clock 24 hours, exactly as [time] does. */
    fun uses24HourClock(context: Context): Boolean = uses24Hour(context)

    /** A chosen hour and minute in the app's own style: 8:30 م / 8:30 AM / 20:30. */
    fun clockTime(context: Context, hour: Int, minute: Int): String {
        val locale = LocaleHelper.numberLocale(context)
        val time = java.time.LocalTime.of(hour.coerceIn(0, 23), minute.coerceIn(0, 59))
        return Digits.of(timeFormatter(locale, timePattern(context)).format(time))
    }

    /** A short countdown such as 2:14:05 or 9:30. */
    fun countdown(duration: Duration): String {
        val total = duration.seconds.coerceAtLeast(0)
        val hours = total / 3600
        val minutes = (total % 3600) / 60
        val seconds = total % 60
        val text = if (hours > 0) {
            String.format(Locale.US, "%d:%02d:%02d", hours, minutes, seconds)
        } else {
            String.format(Locale.US, "%d:%02d", minutes, seconds)
        }
        return Digits.of(text)
    }

    fun hijri(context: Context, date: LocalDate, offsetDays: Int): String {
        val shifted = date.plusDays(offsetDays.toLong())
        val (year, month, day) = HijriTable.toHijriOrNull(shifted) ?: return "—"
        val months = context.resources.getStringArray(R.array.hijri_months)
        val monthName = months.getOrElse(month - 1) { "" }
        return Digits.of(day) + " " + monthName + " " + Digits.of(year)
    }

    /** "ديسمبر 2026" — the month screen title and the header of a shared table. */
    fun monthTitle(context: Context, month: java.time.YearMonth): String {
        val months = context.resources.getStringArray(R.array.gregorian_months)
        val name = months.getOrElse(month.monthValue - 1) { "" }
        return Digits.of("$name ${month.year}")
    }

    fun gregorian(context: Context, date: LocalDate): String {
        // The genitive table: "5 января", not "5 январь".
        val months = context.resources.getStringArray(R.array.gregorian_months_date)
        val weekdays = context.resources.getStringArray(R.array.weekdays_short)
        val monthName = months.getOrElse(date.monthValue - 1) { "" }
        val weekday = weekdays.getOrElse(date.dayOfWeek.value % 7) { "" }
        return Digits.of("$weekday ${date.dayOfMonth} $monthName ${date.year}")
    }

    fun gregorianShort(context: Context, date: LocalDate): String {
        val months = context.resources.getStringArray(R.array.gregorian_months_date)
        val monthName = months.getOrElse(date.monthValue - 1) { "" }
        return Digits.of("${date.dayOfMonth} $monthName")
    }

    fun hijriDay(date: LocalDate, offsetDays: Int): Int {
        val shifted = date.plusDays(offsetDays.toLong())
        return HijriTable.toHijri(shifted).third
    }

    fun weekdayIndex(date: LocalDate): Int = date.dayOfWeek.value % 7
}
