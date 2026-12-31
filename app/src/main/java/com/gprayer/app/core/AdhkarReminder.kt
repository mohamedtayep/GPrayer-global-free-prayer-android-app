package com.gprayer.app.core

import android.app.AlarmManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.os.Build
import com.gprayer.app.notify.AdhkarReminderReceiver
import java.time.LocalDate
import java.time.ZonedDateTime

/**
 * SPEC: a reminder for the adhkar after the prayer, a chosen number of minutes after the adhan.
 * One alarm at a time: it fires, reminds, and sets the next one, so the app never needs to be
 * opened for the reminder to keep coming.
 */
object AdhkarReminder {

    private const val REQUEST = 8300

    fun cancel(context: Context) {
        Prefs.init(context)
        val manager = context.getSystemService(Context.ALARM_SERVICE) as? AlarmManager ?: return
        manager.cancel(pending(context, PendingIntent.FLAG_UPDATE_CURRENT))
    }

    /** Puts the next reminder on the clock, or takes the alarm off when the setting is off. */
    fun schedule(context: Context) {
        Prefs.init(context)
        val manager = context.getSystemService(Context.ALARM_SERVICE) as? AlarmManager ?: return
        // المفتاح الرئيسي بيقفل كل حاجة (بند ٩): التذكير ده ماكانش بيبص عليه.
        if (!Prefs.notificationsEnabled) {
            manager.cancel(pending(context, PendingIntent.FLAG_UPDATE_CURRENT))
            return
        }
        if (!Prefs.adhkarAfterPrayer) {
            manager.cancel(pending(context, PendingIntent.FLAG_UPDATE_CURRENT))
            return
        }
        val next = nextReminder(context) ?: return
        val millis = next.toInstant().toEpochMilli()
        val pi = pending(context, PendingIntent.FLAG_UPDATE_CURRENT)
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

    /** The first prayer whose reminder is still ahead: today's, or tomorrow's fajr. */
    fun nextReminder(context: Context): ZonedDateTime? {
        val zone = Prefs.zone()
        val now = ZonedDateTime.now(zone)
        val minutes = Prefs.adhkarAfterMinutes
        var day = LocalDate.now(zone)
        for (step in 0..1) {
            val times = TimesRepository.day(day)
            for (prayer in Prayer.five) {
                // SPEC (محمد): تذكير أذكار بعد الصلاة بيعدّي بعد **الإقامة**، مش بعد الأذان:
                // وقت الصلاة + مدة إقامتها + المدة اللي المستخدم اختارها (٥ إلى ٦٠، افتراضي ٢٥).
                val iqama = Prefs.iqamaFor(Prayer.five.indexOf(prayer).coerceAtLeast(0))
                val at = times.at(prayer).plusMinutes((iqama + minutes).toLong())
                if (at.isAfter(now)) return at
            }
            day = day.plusDays(1)
        }
        return null
    }

    private fun pending(context: Context, flags: Int): PendingIntent {
        var all = flags
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) all = all or PendingIntent.FLAG_IMMUTABLE
        return PendingIntent.getBroadcast(context, REQUEST, Intent(context, AdhkarReminderReceiver::class.java), all)
    }
}
