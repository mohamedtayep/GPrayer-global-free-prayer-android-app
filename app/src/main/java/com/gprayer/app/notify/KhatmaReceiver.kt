package com.gprayer.app.notify

import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import com.gprayer.app.R
import com.gprayer.app.core.KhatmaScheduler
import com.gprayer.app.core.LocaleHelper
import com.gprayer.app.core.Prefs
import com.gprayer.app.ui.KhatmaActivity

/** The daily "your portion today" nudge. */
class KhatmaReceiver : BroadcastReceiver() {

    override fun onReceive(context: Context, intent: Intent) {
        Prefs.init(context)
        if (Prefs.khatmaReminderHour >= 0 && NotificationHelper.canNotify(context)) {
            val localized = LocaleHelper.localized(context)
            val remaining = (604 - Prefs.khatmaPagesDone).coerceAtLeast(0)
            val pages = minOf(KhatmaScheduler.dailyAyahs(context), remaining)
            if (pages > 0) {
                val open = Intent(context, KhatmaActivity::class.java).apply {
                    flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
                }
                var flags = PendingIntent.FLAG_UPDATE_CURRENT
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) flags = flags or PendingIntent.FLAG_IMMUTABLE
                val pi = PendingIntent.getActivity(context, 8101, open, flags)
                val notification = NotificationCompat.Builder(context, NotificationHelper.CHANNEL_SILENT)
                    .setSmallIcon(R.drawable.ic_notification)
                    .setContentTitle(localized.getString(R.string.khatma_title))
                    .setContentText(localized.getString(R.string.khatma_daily, pages))
                    .setPriority(NotificationCompat.PRIORITY_DEFAULT)
                    .setAutoCancel(true)
                    .setContentIntent(pi)
                    .build()
                try {
                    NotificationManagerCompat.from(context).notify(3100, notification)
                } catch (e: SecurityException) {
                    // Permission revoked.
                }
            }
        }
        KhatmaScheduler.reschedule(context)
    }
}
