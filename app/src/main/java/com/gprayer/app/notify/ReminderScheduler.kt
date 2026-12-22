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

    private const val REQUEST_BASE = 8300
    private const val MORNING_HOUR = 6
    private const val EVENING_HOUR = 18

    /** How long after the prayer the adhkar reminder arrives: the prayer itself comes first. */
    private const val AFTER_PRAYER_MINUTES = 20L
    private const val EVE_BEFORE_HOUR = 20

    private fun requestCode(kind: Int): Int = REQUEST_BASE + kind

    private fun pendingIntent(context: Context, kind: Int): PendingIntent {
        val intent = Intent(context, ReminderReceiver::class.java).putExtra(EXTRA_KIND, kind)
        var flags = PendingIntent.FLAG_UPDATE_CURRENT
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) flags = flags or PendingIntent.FLAG_IMMUTABLE
        return PendingIntent.getBroadcast(context, requestCode(kind), intent, flags)
    }

    /** The first time this prayer has passed (plus the gap) and is still ahead of now. */
    private fun afterPrayer(prayer: Prayer, now: ZonedDateTime): ZonedDateTime {
        var day = now.toLocalDate()
        for (step in 0..1) {
            val at = TimesRepository.day(day).at(prayer).plusMinutes(AFTER_PRAYER_MINUTES)
            if (at.isAfter(now)) return at
            day = day.plusDays(1)
        }
        return now.plusDays(1)
    }

    /** Next time this reminder should fire: today if it is still ahead, else its next slot. */
    private fun nextRun(kind: Int, now: ZonedDateTime): ZonedDateTime {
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
            MORNING -> afterPrayer(Prayer.FAJR, now)
            EVENING -> afterPrayer(Prayer.ASR, now)
            FRIDAY -> at(EVE_BEFORE_HOUR, DayOfWeek.THURSDAY)
            FAST_MONDAY -> at(EVE_BEFORE_HOUR, DayOfWeek.SUNDAY)
            FAST_THURSDAY -> at(EVE_BEFORE_HOUR, DayOfWeek.WEDNESDAY)
            WARD -> {
                var candidate = now.withHour(Prefs.wardReminderHour)
                    .withMinute(Prefs.wardReminderMinute).withSecond(0).withNano(0)
                if (!candidate.isAfter(now)) candidate = candidate.plusDays(1)
                candidate
            }
            else -> at(MORNING_HOUR)
        }
    }

    /** The next fire time of each reminder, soonest first — the alarms screen lists them. */
    fun upcoming(context: Context): List<Pair<Int, ZonedDateTime>> {
        Prefs.init(context)
        val now = ZonedDateTime.now(Prefs.zone())
        return listOf(MORNING, EVENING, FRIDAY, FAST_MONDAY, FAST_THURSDAY, WARD)
            .map { it to nextRun(it, now) }
            .sortedBy { it.second }
    }

    fun reschedule(context: Context) {
        Prefs.init(context)
        val manager = context.getSystemService(Context.ALARM_SERVICE) as? AlarmManager ?: return
        val kinds = listOf(MORNING, EVENING, FRIDAY, FAST_MONDAY, FAST_THURSDAY, WARD)
        val now = ZonedDateTime.now(Prefs.zone())
        for (kind in kinds) {
            val pi = pendingIntent(context, kind)
            // SPEC: the ward has its own switch; the other reminders follow the adhkar one.
            val enabled = if (kind == WARD) Prefs.wardReminderOn else Prefs.adhkarRemindersOn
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
