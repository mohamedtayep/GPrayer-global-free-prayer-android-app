package com.gprayer.app.core

import android.app.AlarmManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.os.Build
import com.gprayer.app.notify.DailyReceiver
import com.gprayer.app.notify.RenewReceiver
import java.time.ZonedDateTime

/** One quiet notification a day: an ayah or a hadith. */
object DailyScheduler {

    private const val REQUEST = 8200
    private const val REQUEST_RENEW = 8202

    const val ACTION_RENEW = "com.gprayer.app.action.DAILY_RENEW"

    /**
     * SPEC: day 1 — 00:05 every night: roll the prayer-alarm window forward while the
     * last scheduled day is still ahead, so the app never depends on being opened.
     */
    fun scheduleRenewal(context: Context) {
        Prefs.init(context)
        val manager = context.getSystemService(Context.ALARM_SERVICE) as? AlarmManager ?: return
        var flags = PendingIntent.FLAG_UPDATE_CURRENT
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) flags = flags or PendingIntent.FLAG_IMMUTABLE
        val intent = Intent(context, RenewReceiver::class.java).setAction(ACTION_RENEW)
        val pi = PendingIntent.getBroadcast(context, REQUEST_RENEW, intent, flags)
        val zone = Prefs.zone()
        var next = ZonedDateTime.now(zone).withHour(0).withMinute(5).withSecond(0).withNano(0)
        if (!next.isAfter(ZonedDateTime.now(zone))) next = next.plusDays(1)
        val millis = next.toInstant().toEpochMilli()
        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
                manager.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, millis, pi)
            } else {
                manager.setExact(AlarmManager.RTC_WAKEUP, millis, pi)
            }
        } catch (e: SecurityException) {
            manager.set(AlarmManager.RTC_WAKEUP, millis, pi)
        }
    }

    fun reschedule(context: Context) {
        Prefs.init(context)
        val manager = context.getSystemService(Context.ALARM_SERVICE) as? AlarmManager ?: return
        var flags = PendingIntent.FLAG_UPDATE_CURRENT
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) flags = flags or PendingIntent.FLAG_IMMUTABLE
        val pi = PendingIntent.getBroadcast(context, REQUEST, Intent(context, DailyReceiver::class.java), flags)
        if (!Prefs.dailyEnabled) {
            manager.cancel(pi)
            return
        }
        val zone = Prefs.zone()
        var next = ZonedDateTime.now(zone)
            .withHour(Prefs.dailyHour).withMinute(Prefs.dailyMinute).withSecond(0).withNano(0)
        if (!next.isAfter(ZonedDateTime.now(zone))) next = next.plusDays(1)
        val millis = next.toInstant().toEpochMilli()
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
