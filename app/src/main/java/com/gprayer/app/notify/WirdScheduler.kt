package com.gprayer.app.notify

import android.app.AlarmManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.os.Build
import com.gprayer.app.R
import com.gprayer.app.core.Prefs
import java.time.ZonedDateTime

/**
 * SPEC: the daily portion — one quiet reminder a day, at the hour the reader picked, off until
 * they ask for it. It carries the portion they are on and opens the reader at it.
 */
object WirdScheduler {

    private const val REQUEST = 7101

    private fun pendingIntent(context: Context): PendingIntent {
        val intent = Intent(context, WirdReceiver::class.java)
        var flags = PendingIntent.FLAG_UPDATE_CURRENT
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) flags = flags or PendingIntent.FLAG_IMMUTABLE
        return PendingIntent.getBroadcast(context, REQUEST, intent, flags)
    }

    fun reschedule(context: Context) {
        Prefs.init(context)
        val manager = context.getSystemService(Context.ALARM_SERVICE) as? AlarmManager ?: return
        val pi = pendingIntent(context)
        manager.cancel(pi)
        if (!Prefs.wirdReminderOn || !Prefs.notificationsEnabled) return
        val now = ZonedDateTime.now(Prefs.zone())
        var at = now.withHour(Prefs.wirdReminderHour).withMinute(0).withSecond(0).withNano(0)
        if (!at.isAfter(now)) at = at.plusDays(1)
        try {
            manager.setInexactRepeating(
                AlarmManager.RTC_WAKEUP,
                at.toInstant().toEpochMilli(),
                AlarmManager.INTERVAL_DAY,
                pi
            )
        } catch (e: Exception) {
            // A reminder that cannot be armed only means no reminder; the app still works.
        }
    }
}

/** The daily portion, shown as a quiet line that opens the reader where the reader stopped. */
class WirdReceiver : BroadcastReceiver() {

    override fun onReceive(context: Context, intent: Intent) {
        Prefs.init(context)
        if (!Prefs.wirdReminderOn || !Prefs.notificationsEnabled) return
        if (!NotificationHelper.canNotify(context)) return
        NotificationHelper.showWirdReminder(
            context,
            context.getString(R.string.wird_reminder_title),
            context.getString(R.string.wird_reminder_body)
        )
    }
}
