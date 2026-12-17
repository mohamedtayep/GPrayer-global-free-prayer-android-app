package com.gprayer.app.notify

import android.app.AlarmManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.os.Build
import com.gprayer.app.core.Prayer
import com.gprayer.app.core.Prefs
import com.gprayer.app.core.TimesRepository
import java.time.ZonedDateTime

/**
 * Schedules local alarms for the next few days of prayers. Nothing leaves the device.
 * Everything is rebuilt on boot, on a time zone change and whenever settings change.
 */
object PrayerAlarmScheduler {

    const val ACTION_PRAYER_ALARM = "com.gprayer.app.action.PRAYER_ALARM"
    const val EXTRA_PRAYER = "prayer"
    const val EXTRA_TIME = "time"
    const val EXTRA_PRE = "pre"

    private const val DAYS_AHEAD = 30
    private const val REQUEST_BASE = 100
    private const val PRE_OFFSET = 50

    private fun alarmManager(context: Context): AlarmManager? =
        context.getSystemService(Context.ALARM_SERVICE) as? AlarmManager

    private fun pendingIntent(
        context: Context,
        requestCode: Int,
        prayer: Prayer?,
        atMillis: Long,
        pre: Boolean = false
    ): PendingIntent {
        val intent = Intent(context, PrayerAlarmReceiver::class.java).apply {
            action = ACTION_PRAYER_ALARM
            if (prayer != null) {
                putExtra(EXTRA_PRAYER, prayer.key)
                putExtra(EXTRA_TIME, atMillis)
                putExtra(EXTRA_PRE, pre)
            }
        }
        var flags = PendingIntent.FLAG_UPDATE_CURRENT
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) flags = flags or PendingIntent.FLAG_IMMUTABLE
        return PendingIntent.getBroadcast(context, requestCode, intent, flags)
    }

    fun reschedule(context: Context) {
        Prefs.init(context)
        // The quiet reminders ride along with every prayer-alarm rebuild.
        ReminderScheduler.reschedule(context)
        val manager = alarmManager(context) ?: return

        // Clear the window we manage.
        for (day in 0 until DAYS_AHEAD) {
            for (prayer in Prayer.five) {
                val rc = REQUEST_BASE + day * 10 + prayer.ordinal
                cancelIfPresent(context, manager, rc)
                cancelIfPresent(context, manager, rc + PRE_OFFSET)
            }
        }

        if (!Prefs.notificationsEnabled) return

        val now = ZonedDateTime.now(Prefs.zone())
        val preMinutes = Prefs.preAlertMinutes
        for (day in 0 until DAYS_AHEAD) {
            val date = now.toLocalDate().plusDays(day.toLong())
            val dayTimes = TimesRepository.day(date)
            for (prayer in Prayer.five) {
                if (!Prefs.notifyFor(prayer)) continue
                val at = dayTimes.at(prayer)
                if (!at.isAfter(now)) continue
                val millis = at.toInstant().toEpochMilli()
                val rc = REQUEST_BASE + day * 10 + prayer.ordinal
                val pi = pendingIntent(context, rc, prayer, millis)
                schedule(manager, millis, pi)
                if (preMinutes > 0) {
                    val preAt = at.minusMinutes(preMinutes.toLong())
                    if (preAt.isAfter(now)) {
                        val preMillis = preAt.toInstant().toEpochMilli()
                        schedule(manager, preMillis, pendingIntent(context, rc + PRE_OFFSET, prayer, millis, pre = true))
                    }
                }
            }
        }
    }

    private fun cancelIfPresent(context: Context, manager: AlarmManager, rc: Int) {
        val existing = PendingIntent.getBroadcast(
                    context,
                    rc,
                    Intent(context, PrayerAlarmReceiver::class.java).setAction(ACTION_PRAYER_ALARM),
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M)
                        PendingIntent.FLAG_NO_CREATE or PendingIntent.FLAG_IMMUTABLE
                    else PendingIntent.FLAG_NO_CREATE
                )
        if (existing != null) {
            manager.cancel(existing)
            existing.cancel()
        }
    }

    private fun schedule(manager: AlarmManager, atMillis: Long, pi: PendingIntent) {
        try {
            when {
                Build.VERSION.SDK_INT >= Build.VERSION_CODES.S && !manager.canScheduleExactAlarms() ->
                    manager.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, atMillis, pi)
                Build.VERSION.SDK_INT >= Build.VERSION_CODES.M ->
                    manager.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, atMillis, pi)
                Build.VERSION.SDK_INT >= Build.VERSION_CODES.LOLLIPOP ->
                    manager.setExact(AlarmManager.RTC_WAKEUP, atMillis, pi)
                else ->
                    manager.set(AlarmManager.RTC_WAKEUP, atMillis, pi)
            }
        } catch (e: SecurityException) {
            manager.set(AlarmManager.RTC_WAKEUP, atMillis, pi)
        }
    }
}
