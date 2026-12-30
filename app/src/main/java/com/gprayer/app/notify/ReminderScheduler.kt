package com.gprayer.app.notify

import android.app.AlarmManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.os.Build
import com.gprayer.app.core.Prayer
import com.gprayer.app.core.Prefs
import com.gprayer.app.core.TimesRepository
import java.time.DayOfWeek
import java.time.ZonedDateTime

/**
 * The quiet reminders: morning and evening adhkar, Friday, and the voluntary fasts.
 * One master switch (the app's notifications toggle) and fixed, sensible times, so
 * the settings screen does not grow a row for each of them.
 */
object ReminderScheduler {

    const val EXTRA_KIND = "reminder_kind"

    const val MORNING = 1
    const val EVENING = 2
    const val FRIDAY = 3
    const val FAST_MONDAY = 4
    const val FAST_THURSDAY = 5

    /** The daily ward: the reminder that brings the reader back to his page every day. */
    const val WARD = 6

    /** «صليت؟» بعد كل فريضة: خمس تذكيرات، واحد لكل صلاة. */
    const val PRAYED_BASE = 10
    const val WHITE_EVE = 20
    const val WHITE_DAY = 21

    private const val REQUEST_BASE = 8300
    private const val MORNING_HOUR = 6
    private const val EVENING_HOUR = 18

    /** How long after the prayer the adhkar reminder arrives: the prayer itself comes first. */
    private fun afterPrayerMinutes(): Long = Prefs.prayedMinutes.toLong()
    private const val EVE_BEFORE_HOUR = 20

    /** كل التذكيرات اللي بتتجدول، ومعاها الخمس صلوات وليلة/صباح البيض. */
    private fun kinds(): List<Int> = listOf(
        MORNING, EVENING, FRIDAY, FAST_MONDAY, FAST_THURSDAY, WARD, WHITE_EVE, WHITE_DAY
    ) + (0..4).map { PRAYED_BASE + it }

    /** الساعة الافتراضية لكل تنبيه — نفس اللي كان شغال قبل ما الوقت يبقى في يد المستخدم. */
    fun defaultHour(kind: Int): Int = when (kind) {
        MORNING -> Prefs.adhkarMorningHour
        EVENING -> Prefs.adhkarEveningHour
        FRIDAY -> Prefs.fridayReminderHour
        FAST_MONDAY, FAST_THURSDAY -> EVE_BEFORE_HOUR
        WARD -> Prefs.wardReminderHour
        WHITE_EVE -> EVE_BEFORE_HOUR
        WHITE_DAY -> MORNING_HOUR
        else -> EVE_BEFORE_HOUR
    }

    /** الافتراضي لما المستخدم ما لمسش مفتاح التنبيه ده: نفس مفاتيح المجموعة القديمة. */
    fun defaultEnabled(kind: Int): Boolean = when {
        kind == WARD -> Prefs.wardReminderOn
        kind in PRAYED_BASE until PRAYED_BASE + 5 -> Prefs.prayedReminderOn
        kind == WHITE_EVE || kind == WHITE_DAY -> Prefs.whiteDaysReminderOn
        else -> Prefs.adhkarRemindersOn
    }

    private fun requestCode(kind: Int): Int = REQUEST_BASE + kind

    private fun pendingIntent(context: Context, kind: Int): PendingIntent {
        val intent = Intent(context, ReminderReceiver::class.java).putExtra(EXTRA_KIND, kind)
        var flags = PendingIntent.FLAG_UPDATE_CURRENT
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) flags = flags or PendingIntent.FLAG_IMMUTABLE
        return PendingIntent.getBroadcast(context, requestCode(kind), intent, flags)
    }

    /** The first time this prayer has passed (plus the gap) and is still ahead of now. */
    private fun afterPrayer(prayer: Prayer, now: ZonedDateTime, gap: Long = afterPrayerMinutes()): ZonedDateTime {
        var day = now.toLocalDate()
        for (step in 0..1) {
            val at = TimesRepository.day(day).at(prayer).plusMinutes(gap)
            if (at.isAfter(now)) return at
            day = day.plusDays(1)
        }
        return now.plusDays(1)
    }

    /** Next time this reminder should fire: today if it is still ahead, else its next slot. */
    /** نفس منطق `at` بس بالدقائق كمان — لاختيار المستخدم. */
    private fun at(hour: Int, day: DayOfWeek?, minute: Int, now: ZonedDateTime): ZonedDateTime {
        var candidate = now.withHour(hour).withMinute(minute).withSecond(0).withNano(0)
        if (day != null) {
            while (candidate.dayOfWeek != day) candidate = candidate.plusDays(1)
        }
        if (!candidate.isAfter(now)) candidate = candidate.plusDays(1)
        if (day != null) {
            while (candidate.dayOfWeek != day) candidate = candidate.plusDays(1)
        }
        return candidate
    }

    private fun nextRun(kind: Int, now: ZonedDateTime): ZonedDateTime {
        // الوقت اللي المستخدم اختاره بنفسه هو اللي يحكم؛ لو ما اختارش، السلوك الذكي زي ما هو.
        val chosen = Prefs.reminderTimeOrNull(kind)
        if (chosen != null) {
            val hour = chosen.first
            val minute = chosen.second
            return when (kind) {
                FRIDAY -> at(hour, DayOfWeek.FRIDAY, minute, now)
                FAST_MONDAY -> at(hour, DayOfWeek.SUNDAY, minute, now)
                FAST_THURSDAY -> at(hour, DayOfWeek.WEDNESDAY, minute, now)
                WARD -> {
                    var candidate = now.withHour(hour).withMinute(minute).withSecond(0).withNano(0)
                    if (!candidate.isAfter(now)) candidate = candidate.plusDays(1)
                    candidate
                }
                WHITE_EVE -> whiteDays(now, eve = true, hour = hour, minute = minute)
                WHITE_DAY -> whiteDays(now, eve = false, hour = hour, minute = minute)
                else -> at(hour, null, minute, now)
            }
        }
        fun at(hour: Int, day: DayOfWeek? = null): ZonedDateTime {
            var candidate = now.withHour(hour).withMinute(0).withSecond(0).withNano(0)
            if (day != null) {
                while (candidate.dayOfWeek != day) candidate = candidate.plusDays(1)
            }
            if (!candidate.isAfter(now)) candidate = candidate.plusDays(1)
            if (day != null) {
                while (candidate.dayOfWeek != day) candidate = candidate.plusDays(1)
            }
            return candidate
        }
        return when (kind) {
            // SPEC: the morning adhkar follow fajr and the evening adhkar follow asr - a fixed
            // 6:00 and 18:00 told a reader in the north to remember in the dark.
            // وقت أذكار الصباح/المساء بقى في يد المستخدم، زي أي تذكير تاني
            MORNING -> at(Prefs.adhkarMorningHour, null, Prefs.adhkarMorningMinute, now)
            EVENING -> at(Prefs.adhkarEveningHour, null, Prefs.adhkarEveningMinute, now)
            FRIDAY -> at(Prefs.fridayReminderHour, DayOfWeek.FRIDAY)
            FAST_MONDAY -> at(EVE_BEFORE_HOUR, DayOfWeek.SUNDAY)
            FAST_THURSDAY -> at(EVE_BEFORE_HOUR, DayOfWeek.WEDNESDAY)
            // «صليت؟» بعد كل فريضة، بعد المدة اللي اختارها المستخدم
            // SPEC (محمد): «صليت؟» بعد الإقامة، مش بعد الأذان: وقت الصلاة + مدة إقامتها + ٢٠ دقيقة
            // SPEC (محمد): «صليت؟» بعد الأذان ٢٠ دقيقة، ثابت.
            in PRAYED_BASE until PRAYED_BASE + 5 ->
                afterPrayer(Prayer.five[kind - PRAYED_BASE], now, 20L)
            // الأيام البيض: تذكير ليلة ١٣/١٤/١٥، وتذكير صباح اليوم نفسه
            WHITE_EVE -> whiteDays(now, eve = true)
            // SPEC (محمد): تنبيه الأيام البيض قبل اليوم نفسه (يوم ١٢/١٣/١٤ مساءً)
            WHITE_DAY -> whiteDays(now, eve = true)
            WARD -> {
                var candidate = now.withHour(Prefs.wardReminderHour)
                    .withMinute(Prefs.wardReminderMinute).withSecond(0).withNano(0)
                if (!candidate.isAfter(now)) candidate = candidate.plusDays(1)
                candidate
            }
            else -> at(MORNING_HOUR)
        }
    }

    /** أول ليلة/صباح للأيام البيض (١٣/١٤/١٥ من الشهر الهجري) بعد الوقت الحالي. */
    private fun whiteDays(now: ZonedDateTime, eve: Boolean, hour: Int? = null, minute: Int = 0): ZonedDateTime {
        // SPEC: الدقيقة اللي المستخدم اختارها بتتحترم زي الساعة — قبل كده كانت بتتحوّل لـ:00.
        fun at(date: java.time.LocalDate, hour: Int, minute: Int): ZonedDateTime =
            date.atTime(hour, minute).atZone(now.zone)
        var day = now.toLocalDate()
        for (step in 0..70) {
            val hijri = runCatching { com.gprayer.app.core.HijriTable.toHijri(day) }.getOrNull()
            if (hijri != null) {
                val white = hijri.third in 13..15
                val tomorrow = runCatching {
                    com.gprayer.app.core.HijriTable.toHijri(day.plusDays(1))
                }.getOrNull()
                val whiteTomorrow = tomorrow != null && tomorrow.third in 13..15
                if (eve && whiteTomorrow) {
                    val candidate = at(day, hour ?: EVE_BEFORE_HOUR, minute)
                    if (candidate.isAfter(now)) return candidate
                }
                if (!eve && white) {
                    val candidate = at(day, hour ?: MORNING_HOUR, minute)
                    if (candidate.isAfter(now)) return candidate
                }
            }
            day = day.plusDays(1)
        }
        return now.plusDays(1)
    }

    /** The next fire time of each reminder, soonest first — the alarms screen lists them. */
    fun upcoming(context: Context): List<Pair<Int, ZonedDateTime>> {
        Prefs.init(context)
        val now = ZonedDateTime.now(Prefs.zone())
        return kinds()
            .map { it to nextRun(it, now) }
            .sortedBy { it.second }
    }

    fun reschedule(context: Context) {
        Prefs.init(context)
        val manager = context.getSystemService(Context.ALARM_SERVICE) as? AlarmManager ?: return
        val kinds = kinds()
        val now = ZonedDateTime.now(Prefs.zone())
        for (kind in kinds) {
            val pi = pendingIntent(context, kind)
            // SPEC: the ward has its own switch; the other reminders follow the adhkar one.
            val enabled = Prefs.reminderOn(kind, defaultEnabled(kind))
            if (!Prefs.notificationsEnabled || !enabled) {
                manager.cancel(pi)
                continue
            }
            val millis = nextRun(kind, now).toInstant().toEpochMilli()
            try {
                when {
                    Build.VERSION.SDK_INT >= Build.VERSION_CODES.S && !manager.canScheduleExactAlarms() ->
                        manager.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, millis, pi)
                    Build.VERSION.SDK_INT >= Build.VERSION_CODES.M ->
                        manager.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, millis, pi)
                    else -> manager.set(AlarmManager.RTC_WAKEUP, millis, pi)
                }
            } catch (e: SecurityException) {
                manager.set(AlarmManager.RTC_WAKEUP, millis, pi)
            }
        }
    }
}
