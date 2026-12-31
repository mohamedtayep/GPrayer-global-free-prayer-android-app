package com.gprayer.app.notify

import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import com.gprayer.app.R
import com.gprayer.app.core.DailyContent
import com.gprayer.app.core.DailyScheduler
import com.gprayer.app.core.LocaleHelper
import com.gprayer.app.core.Prefs
import com.gprayer.app.ui.MainActivity

/** Ayah or hadith of the day. */
class DailyReceiver : BroadcastReceiver() {

    override fun onReceive(context: Context, intent: Intent) {
        Prefs.init(context)
        if (Prefs.dailyEnabled && NotificationHelper.canNotify(context)) {
            val localized = LocaleHelper.localized(context)
            val body = if (Prefs.dailyKind == 1) {
                DailyContent.hadithOfDay(context)?.text
            } else {
                DailyContent.ayahOfDay(context)?.text
            }
            if (!body.isNullOrBlank()) {
                val open = Intent(context, MainActivity::class.java).apply {
                    flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
                }
                var flags = PendingIntent.FLAG_UPDATE_CURRENT
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) flags = flags or PendingIntent.FLAG_IMMUTABLE
                val pi = PendingIntent.getActivity(context, 8201, open, flags)
                val title = localized.getString(
                    if (Prefs.dailyKind == 1) R.string.daily_hadith_title else R.string.daily_ayah_title
                )
                val notification = NotificationCompat.Builder(context, NotificationHelper.CHANNEL_REMINDER)
                    .setSmallIcon(R.drawable.ic_stat_gprayer)
                    .setLargeIcon(NotificationHelper.largeIcon(context))
                    .setContentTitle(title)
                    .setContentText(body.take(300))
                    .setStyle(NotificationCompat.BigTextStyle().bigText(body))
                    .setPriority(NotificationCompat.PRIORITY_DEFAULT)
                    .setAutoCancel(true)
                    .setContentIntent(pi)
                    .build()
                try {
                    // عيب (٣٠ ديسمبر): كان ٣٢٠٠ — نفس معرّف الإشعار الدائم (CountdownNotification)،
            // فإشعار آية اليوم كان بيمسح العدّاد الدائم ويحل محله. لكل نوع معرّف لوحده.
            NotificationManagerCompat.from(context).notify(3210, notification)
                } catch (e: SecurityException) {
                    // Permission revoked.
                }
            }
        }
        Thread { runCatching { DailyScheduler.reschedule(context) } }
            .apply { name = "daily-reschedule"; isDaemon = true }.start()
    }
}
