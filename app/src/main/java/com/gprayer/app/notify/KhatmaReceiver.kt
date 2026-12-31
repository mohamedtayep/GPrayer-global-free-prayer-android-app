package com.gprayer.app.notify

import android.app.AlarmManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import com.gprayer.app.R
import com.gprayer.app.core.HifzDigits
import com.gprayer.app.core.KhatmaScheduler
import com.gprayer.app.core.LocaleHelper
import com.gprayer.app.core.Prefs
import com.gprayer.app.ui.KhatmaActivity

/**
 * The daily "your portion today" nudge, with the two things a reader wants from it: a way
 * to say "I read it" without opening the app, and a way to push it a few hours away.
 *
 * The portion it names is worked out from what is left, so a missed day shows up as a
 * bigger portion the next morning rather than as a telling-off.
 *
 * SPEC: day 3 - khatma reminder built on the plan, with control from the notification.
 */
class KhatmaReceiver : BroadcastReceiver() {

    companion object {
        const val ACTION_READ = "com.gprayer.app.khatma.READ"
        const val ACTION_SNOOZE = "com.gprayer.app.khatma.SNOOZE"

        private const val ID = 3100
        private const val REQUEST_READ = 3101
        private const val REQUEST_SNOOZE = 3102
        private const val REQUEST_OPEN = 3103
        private const val SNOOZE_HOURS = 4L

        private fun flags(): Int {
            var flags = PendingIntent.FLAG_UPDATE_CURRENT
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) flags = flags or PendingIntent.FLAG_IMMUTABLE
            return flags
        }
    }

    override fun onReceive(context: Context, intent: Intent) {
        Prefs.init(context)
        when (intent.action) {
            ACTION_READ -> {
                KhatmaScheduler.markRead(context)
                showDone(context)
            }
            ACTION_SNOOZE -> snooze(context)
            else -> showPortion(context)
        }
        KhatmaScheduler.reschedule(context)
    }

    private fun showPortion(context: Context) {
        if (Prefs.khatmaReminderHour < 0 || !Prefs.khatmaReminderOn ||
            !NotificationHelper.canNotify(context)
        ) return
        val portion = KhatmaScheduler.dailyAyahs(context)
        if (portion <= 0) return
        val localized = LocaleHelper.localized(context)
        val open = Intent(context, KhatmaActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
        }
        val notification = NotificationCompat.Builder(context, NotificationHelper.CHANNEL_REMINDER)
            .setSmallIcon(R.drawable.ic_stat_gprayer)
            .setLargeIcon(NotificationHelper.largeIcon(context))
            .setContentTitle(localized.getString(R.string.khatma_title))
            .setContentText(
                localized.getString(
                    R.string.khatma_notice_text,
                    HifzDigits.of(portion),
                    KhatmaScheduler.portionLabel(context)
                )
            )
            .setStyle(
                NotificationCompat.BigTextStyle().bigText(
                    localized.getString(
                        R.string.khatma_notice_text,
                        HifzDigits.of(portion),
                        KhatmaScheduler.portionLabel(context)
                    )
                )
            )
            .setPriority(NotificationCompat.PRIORITY_DEFAULT)
            .setAutoCancel(true)
            .setContentIntent(PendingIntent.getActivity(context, REQUEST_OPEN, open, flags()))
            .addAction(R.drawable.ic_action_read, localized.getString(R.string.khatma_action_read), broadcast(context, ACTION_READ, REQUEST_READ))
            .addAction(R.drawable.ic_action_snooze, localized.getString(R.string.khatma_action_snooze), broadcast(context, ACTION_SNOOZE, REQUEST_SNOOZE))
            .build()
        post(context, notification)
    }

    /** Confirms the day is counted, so the tap does not feel like it vanished. */
    private fun showDone(context: Context) {
        if (!NotificationHelper.canNotify(context)) return
        val localized = LocaleHelper.localized(context)
        val done = KhatmaScheduler.plan(context).done
        val notification = NotificationCompat.Builder(context, NotificationHelper.CHANNEL_REMINDER)
            .setSmallIcon(R.drawable.ic_stat_gprayer)
            .setLargeIcon(NotificationHelper.largeIcon(context))
            .setContentTitle(localized.getString(R.string.khatma_title))
            .setContentText(
                localized.getString(
                    R.string.khatma_notice_done,
                    HifzDigits.of(done),
                    HifzDigits.of(KhatmaScheduler.TOTAL)
                )
            )
            .setPriority(NotificationCompat.PRIORITY_LOW)
            .setAutoCancel(true)
            .build()
        post(context, notification)
    }

    /** Pushes today's nudge a few hours away without touching the plan. */
    private fun snooze(context: Context) {
        val manager = context.getSystemService(Context.ALARM_SERVICE) as? AlarmManager ?: return
        val intent = Intent(context, KhatmaReceiver::class.java)
        val pi = PendingIntent.getBroadcast(context, 8110, intent, flags())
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

    private fun broadcast(context: Context, action: String, request: Int): PendingIntent =
        PendingIntent.getBroadcast(
            context,
            request,
            Intent(context, KhatmaReceiver::class.java).setAction(action),
            flags()
        )

    private fun post(context: Context, notification: android.app.Notification) {
        try {
            NotificationManagerCompat.from(context).notify(ID, notification)
        } catch (e: SecurityException) {
            // The permission was taken away; nothing to show.
        }
    }
}
