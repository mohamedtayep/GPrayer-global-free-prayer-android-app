package com.gprayer.app.core

import android.app.AlarmManager
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import com.gprayer.app.R
import com.gprayer.app.notify.NotificationHelper
import com.gprayer.app.ui.MemorizationActivity
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.ZonedDateTime

/**
 * The memorisation reminder: one quiet notification on the days the plan runs, saying how
 * many ayahs are due and where they start, with a way in and a way to put it off a day.
 *
 * It is built on the plan, not on a fixed hour: if the plan has no day today, nothing
 * fires; if nothing is due, nothing fires either.
 *
 * SPEC: day 3 - a daily reminder built on the memorisation plan.
 */
object HifzReminder {

    const val ACTION_REMIND = "com.gprayer.app.hifz.REMIND"
    const val ACTION_SNOOZE = "com.gprayer.app.hifz.SNOOZE"

    private const val CHANNEL = "hifz_reminder"
    // عيب (٣٠ ديسمبر): كان ٣٣٠٠ — نفس معرّف تذكير الأذكار (AdhkarReminderReceiver)،
    // فتنبيه الحفظ كان بيمسح تنبيه الأذكار والعكس. معرّف مستقل لكل نوع.
    private const val ID = 3310
    private const val REQUEST_ALARM = 8300
    private const val REQUEST_OPEN = 8301
    private const val REQUEST_SNOOZE = 8302
    private const val SNOOZE_HOURS = 4L

    private fun flags(): Int {
        var flags = PendingIntent.FLAG_UPDATE_CURRENT
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) flags = flags or PendingIntent.FLAG_IMMUTABLE
        return flags
    }

    /**
     * The next moment the reminder should fire: the first plan day at [hour] that is still
     * ahead. Pure arithmetic on the clock, so a test can hold it still.
     */
    fun nextFire(now: ZonedDateTime, hour: Int, days: Set<DayOfWeek>): ZonedDateTime {
        val safeHour = hour.coerceIn(0, 23)
        val active = if (days.isEmpty()) DayOfWeek.values().toSet() else days
        var candidate = now.withHour(safeHour).withMinute(0).withSecond(0).withNano(0)
        if (!candidate.isAfter(now)) candidate = candidate.plusDays(1)
        var guard = 0
        while (!active.contains(candidate.dayOfWeek) && guard < 8) {
            candidate = candidate.plusDays(1)
            guard++
        }
        return candidate
    }

    /** Puts the next reminder on the calendar, or takes it away when the hour is off. */
    fun schedule(context: Context, now: ZonedDateTime = ZonedDateTime.now(Prefs.zone())) {
        Prefs.init(context)
        val manager = context.getSystemService(Context.ALARM_SERVICE) as? AlarmManager ?: return
        val pi = PendingIntent.getBroadcast(
            context,
            REQUEST_ALARM,
            Intent(context, HifzReminderReceiver::class.java),
            flags()
        )
        val hour = HifzPrefs.reminderHour(context)
        if (hour < 0) {
            manager.cancel(pi)
            return
        }
        val at = nextFire(now, hour, HifzPrefs.planDays(context))
        val millis = at.toInstant().toEpochMilli()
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

    fun cancel(context: Context) {
        val manager = context.getSystemService(Context.ALARM_SERVICE) as? AlarmManager ?: return
        manager.cancel(
            PendingIntent.getBroadcast(
                context,
                REQUEST_ALARM,
                Intent(context, HifzReminderReceiver::class.java),
                flags()
            )
        )
        NotificationManagerCompat.from(context).cancel(ID)
    }

    /** The line the notification carries: what is due, and where it starts. */
    fun noticeText(context: Context): String {
        val due = HifzPrefs.todayQueue(context)
        if (due.isEmpty()) return context.getString(R.string.hifz_reminder_none)
        val plan = HifzPrefs.plan(context)
        val name = QuranMeta.name(plan.surah)
        val range = name + " " + HifzDigits.of(plan.from) + "\u2013" + HifzDigits.of(plan.to)
        return context.getString(R.string.hifz_reminder_text, HifzDigits.of(due.size), range)
    }

    /** Posts the reminder now, if there is anything to remember. */
    fun notifyNow(context: Context) {
        Prefs.init(context)
        if (HifzPrefs.reminderHour(context) < 0) return
        if (!NotificationHelper.canNotify(context)) return
        // `hasWorkToday` بيسأل السؤال الكامل: النهارده يوم خطة، وفيه ورد مستحق — مش بس
        // إن الطابور مش فاضي. كانت معرّفة ومحدش بيستخدمها.
        if (!hasWorkToday(context)) return
        val due = HifzPrefs.todayQueue(context)
        if (due.isEmpty()) return
        ensureChannel(context)
        val open = Intent(context, MemorizationActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
        }
        val notification = NotificationCompat.Builder(context, CHANNEL)
            .setSmallIcon(R.drawable.ic_notification)
            .setContentTitle(context.getString(R.string.hifz_reminder_title))
            .setContentText(noticeText(context))
            .setPriority(NotificationCompat.PRIORITY_DEFAULT)
            .setAutoCancel(true)
            .setContentIntent(PendingIntent.getActivity(context, REQUEST_OPEN, open, flags()))
            .addAction(0, context.getString(R.string.hifz_reminder_open), PendingIntent.getActivity(context, REQUEST_OPEN, open, flags()))
            .addAction(0, context.getString(R.string.khatma_action_snooze), snoozeIntent(context))
            .build()
        try {
            NotificationManagerCompat.from(context).notify(ID, notification)
        } catch (e: SecurityException) {
            // Permission revoked.
        }
    }

    private fun snoozeIntent(context: Context): PendingIntent = PendingIntent.getBroadcast(
        context,
        REQUEST_SNOOZE,
        Intent(context, HifzReminderReceiver::class.java).setAction(ACTION_SNOOZE),
        flags()
    )

    /** Four hours later, once. */
    fun snooze(context: Context) {
        val manager = context.getSystemService(Context.ALARM_SERVICE) as? AlarmManager ?: return
        val pi = PendingIntent.getBroadcast(
            context,
            8303,
            Intent(context, HifzReminderReceiver::class.java),
            flags()
        )
        val at = System.currentTimeMillis() + SNOOZE_HOURS * 60L * 60L * 1000L
        try {
            when {
                Build.VERSION.SDK_INT >= Build.VERSION_CODES.S && !manager.canScheduleExactAlarms() ->
                    manager.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, at, pi)
                Build.VERSION.SDK_INT >= Build.VERSION_CODES.M ->
                    manager.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, at, pi)
                else -> manager.set(AlarmManager.RTC_WAKEUP, at, pi)
            }
        } catch (e: SecurityException) {
            manager.set(AlarmManager.RTC_WAKEUP, at, pi)
        }
        NotificationManagerCompat.from(context).cancel(ID)
    }

    private fun ensureChannel(context: Context) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return
        val manager = context.getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager ?: return
        if (manager.getNotificationChannel(CHANNEL) != null) return
        val channel = NotificationChannel(
            CHANNEL,
            context.getString(R.string.hifz_reminder_channel),
            NotificationManager.IMPORTANCE_LOW
        ).apply {
            description = context.getString(R.string.hifz_reminder_channel_desc)
            setShowBadge(false)
            enableVibration(false)
            setSound(null, null)
            lockscreenVisibility = Notification.VISIBILITY_PRIVATE
        }
        manager.createNotificationChannel(channel)
    }

    /** Today is a plan day, and the plan has something due. */
    fun hasWorkToday(context: Context, today: LocalDate = LocalDate.now()): Boolean =
        HifzPrefs.isPlanDay(context, today) && HifzPrefs.todayQueue(context, today.toEpochDay()).isNotEmpty()
}

/** Wakes up at the reminder hour, posts the notice, and books the next one. */
class HifzReminderReceiver : BroadcastReceiver() {

    override fun onReceive(context: Context, intent: Intent) {
        Prefs.init(context)
        when (intent.action) {
            HifzReminder.ACTION_SNOOZE -> HifzReminder.snooze(context)
            else -> HifzReminder.notifyNow(context)
        }
        HifzReminder.schedule(context)
    }
}
