package com.gprayer.app.notify

import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import com.gprayer.app.R
import com.gprayer.app.core.AdhkarReminder
import com.gprayer.app.core.LocaleHelper
import com.gprayer.app.core.Prefs
import com.gprayer.app.ui.TasbihActivity

/** SPEC: the adhkar reminder that comes a chosen number of minutes after the adhan. */
class AdhkarReminderReceiver : BroadcastReceiver() {

    override fun onReceive(context: Context, intent: Intent) {
        Prefs.init(context)
        if (Prefs.adhkarAfterPrayer && NotificationHelper.canNotify(context)) {
            val localized = LocaleHelper.localized(context)
            val open = Intent(context, TasbihActivity::class.java).apply {
                flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
                // الضغط على «صليت؟» بيفتح السبحة على مجموعة أذكار بعد الصلاة
                putExtra(TasbihActivity.EXTRA_GROUP, TasbihActivity.GROUP_AFTER_PRAYER)
            }
            var flags = PendingIntent.FLAG_UPDATE_CURRENT
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) flags = flags or PendingIntent.FLAG_IMMUTABLE
            val pi = PendingIntent.getActivity(context, 8301, open, flags)
            val notification = NotificationCompat.Builder(context, NotificationHelper.CHANNEL_REMINDER)
                .setSmallIcon(R.drawable.ic_stat_gprayer)
                .setLargeIcon(NotificationHelper.largeIcon(context))
                .setContentTitle(localized.getString(R.string.adhkar_after_title))
                .setContentText(localized.getString(R.string.adhkar_after_body))
                .setStyle(NotificationCompat.BigTextStyle().bigText(localized.getString(R.string.adhkar_after_body)))
                .setPriority(NotificationCompat.PRIORITY_DEFAULT)
                .setAutoCancel(true)
                .setContentIntent(pi)
                .build()
            try {
                NotificationManagerCompat.from(context).notify(3300, notification)
            } catch (e: SecurityException) {
                // Permission revoked.
            }
        }
        // The reminder keeps its own clock: the next prayer's reminder goes on straight away.
        AdhkarReminder.schedule(context)
    }
}
