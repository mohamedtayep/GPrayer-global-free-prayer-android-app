package com.gprayer.app.core

import android.app.AlarmManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.os.Build
import com.gprayer.app.notify.KhatmaReceiver
import java.time.LocalDate
import java.time.ZonedDateTime

/** One quiet reminder a day for the reading portion. */
object KhatmaScheduler {

    private const val REQUEST = 8100

    fun reschedule(context: Context) {
        Prefs.init(context)
        val manager = context.getSystemService(Context.ALARM_SERVICE) as? AlarmManager ?: return
        val intent = Intent(context, KhatmaReceiver::class.java)
        var flags = PendingIntent.FLAG_UPDATE_CURRENT
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) flags = flags or PendingIntent.FLAG_IMMUTABLE
        val pi = PendingIntent.getBroadcast(context, REQUEST, intent, flags)

        val hour = Prefs.khatmaReminderHour
        if (hour < 0) {
            manager.cancel(pi)
            return
        }
        val zone = Prefs.zone()
        var next = ZonedDateTime.now(zone).withHour(hour).withMinute(0).withSecond(0).withNano(0)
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

    fun dailyPages(): Int = maxOf(1, (604 + Prefs.khatmaDays - 1) / Prefs.khatmaDays)

    /** SPEC: the khatma counts ayahs, not pages — 6,236 ayahs over the chosen days. */
    fun dailyAyahs(context: android.content.Context): Int {
        Prefs.init(context)
        val total = QuranMeta.ayahCounts.sum()
        return maxOf(1, (total + Prefs.khatmaDays - 1) / Prefs.khatmaDays)
    }

    fun expectedByToday(): Int {
        val start = Prefs.khatmaStart
        if (start <= 0L) return 0
        val elapsed = (LocalDate.now().toEpochDay() - start + 1).coerceAtLeast(0)
        return (elapsed * dailyPages()).coerceAtMost(604).toInt()
    }
}
