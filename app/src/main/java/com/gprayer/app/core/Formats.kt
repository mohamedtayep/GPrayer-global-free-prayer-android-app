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
     * بلا كاش: الفورماتر المخزّن كان بيطلع «?:??» في بعض السياقات (اختبار الودجت أثبتها)،
     * وساعة الودجت كانت تطلع غلط. بناء الفورماتر رخيص، والصح أهم.
     */
    private fun timeFormatter(locale: Locale): DateTimeFormatter =
        // العلامة بتتحسب لوحدها من الساعة (marker)، مش من بيانات اللغة اللي بتتقلب
        DateTimeFormatter.ofPattern(if (Prefs.use24Hour) "H:mm" else "h:mm", locale)

    /** 5:12 ص / 5:12 AM */
    fun time(time: ZonedDateTime, context: Context): String {
        val locale = LocaleHelper.numberLocale(context)
        val digits = Digits.of(timeFormatter(locale).format(time))
        // SPEC: 24-hour clocks carry no ص/م - the marker belongs to the 12-hour clock only.
        return if (Prefs.use24Hour) digits else "$digits ${marker(time.hour, locale)}"
    }

    /**
     * الجدول الشهري: الساعة بلا علامة ص/م. الخانة ضيقة والعلامة بتتكرر ٣٠ مرة في العمود،
     * فبتزحم الأرقام من غير ما تضيف معنى — والعمود كله نفس النصفي من اليوم.
     */
    fun timeCompact(time: ZonedDateTime, context: Context): String {
        val locale = LocaleHelper.numberLocale(context)
        val pattern = if (Prefs.use24Hour) "H:mm" else "h:mm"
        return Digits.of(DateTimeFormatter.ofPattern(pattern, locale).format(time))
    }

    /** Clock digits and the AM/PM marker, kept apart so the marker can be set smaller. */
    fun timeParts(context: Context, time: ZonedDateTime): Pair<String, String> {
        val locale = LocaleHelper.numberLocale(context)
        val pattern = if (Prefs.use24Hour) "H:mm" else "h:mm"
        val digits = Digits.of(DateTimeFormatter.ofPattern(pattern, locale).format(time))
        // SPEC: 24-hour clocks carry no ص/م - the marker belongs to the 12-hour clock only.
        // The marker comes from the hour itself: some devices' locale data flips ص and م.
        val suffix = if (Prefs.use24Hour) "" else marker(time.hour, locale)
        return digits to suffix
    }

    /** ص for the morning half, م for the evening half — or the locale's own words. */
    private fun marker(hour: Int, locale: Locale): String {
        val arabic = locale.language == "ar"
        return if (arabic) {
            if (hour < 12) "ص" else "م"
        } else {
            if (hour < 12) "AM" else "PM"
        }
    }

    /** A clock hour in the app's own style: 9:00 م / 9:00 PM. */
    fun clockHour(context: Context, hour: Int): String {
        val locale = LocaleHelper.numberLocale(context)
        val time = java.time.LocalTime.of(hour.coerceIn(0, 23), 0)
        val digits = DateTimeFormatter.ofPattern(if (Prefs.use24Hour) "H:mm" else "h:mm", locale).format(time)
        return if (Prefs.use24Hour) digits else "$digits ${marker(hour, locale)}"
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

    /**
     * A playback clock such as 6:59 or 136:56. Seconds are computed once from the whole
     * duration, so a rounded second can never read ":60".
     */
    fun clock(ms: Long): String {
        val total = (ms.coerceAtLeast(0L)) / 1000L
        return String.format(Locale.US, "%d:%02d", total / 60L, total % 60L)
    }

    fun hijri(context: Context, date: LocalDate, offsetDays: Int): String {
        val shifted = date.plusDays(offsetDays.toLong())
        val (year, month, day) = HijriTable.toHijri(shifted)
        val months = context.resources.getStringArray(R.array.hijri_months)
        val monthName = months.getOrElse(month - 1) { "" }
        return Digits.of(day) + " " + monthName + " " + Digits.of(year)
    }

    /** "ديسمبر 2026" — the month screen title and the header of a shared table. */
    fun monthTitle(context: Context, month: java.time.YearMonth): String {
        val months = context.resources.getStringArray(R.array.gregorian_months)
        val name = months.getOrElse(month.monthValue - 1) { "" }
        return "$name ${month.year}"
    }

    fun gregorian(context: Context, date: LocalDate): String {
        val months = context.resources.getStringArray(R.array.gregorian_months)
        val weekdays = context.resources.getStringArray(R.array.weekdays_short)
        val monthName = months.getOrElse(date.monthValue - 1) { "" }
        val weekday = weekdays.getOrElse(date.dayOfWeek.value % 7) { "" }
        return "$weekday ${date.dayOfMonth} $monthName ${date.year}"
    }

    fun gregorianShort(context: Context, date: LocalDate): String {
        val months = context.resources.getStringArray(R.array.gregorian_months)
        val monthName = months.getOrElse(date.monthValue - 1) { "" }
        return "${date.dayOfMonth} $monthName"
    }

    fun hijriDay(date: LocalDate, offsetDays: Int): Int {
        val shifted = date.plusDays(offsetDays.toLong())
        return HijriTable.toHijri(shifted).third
    }

    fun weekdayIndex(date: LocalDate): Int = date.dayOfWeek.value % 7
}
