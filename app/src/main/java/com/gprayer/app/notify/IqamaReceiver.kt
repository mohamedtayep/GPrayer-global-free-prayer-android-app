package com.gprayer.app.notify

import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import com.gprayer.app.R
import com.gprayer.app.core.LocaleHelper
import com.gprayer.app.core.Prefs
import com.gprayer.app.ui.MainActivity

/** The iqama countdown finished. */
class IqamaReceiver : BroadcastReceiver() {

    override fun onReceive(context: Context, intent: Intent) {
        Prefs.init(context)
        Prefs.iqamaEndAt = 0L
        if (!NotificationHelper.canNotify(context)) return
        val localized = LocaleHelper.localized(context)
        var flags = PendingIntent.FLAG_UPDATE_CURRENT
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) flags = flags or PendingIntent.FLAG_IMMUTABLE
        val open = PendingIntent.getActivity(
            context,
            8601,
            Intent(context, MainActivity::class.java).apply {
                this.flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
                putExtra(MainActivity.EXTRA_STAY, true)
            },
            flags
        )
        // SPEC: the tone is the reader's own choice, and the channel id carries it because
        // Android freezes a channel's sound after creation.
        val notification = NotificationCompat.Builder(
            context, NotificationHelper.iqamaChannel(context, Prefs.iqamaTone)
        )
            .setSmallIcon(R.drawable.ic_notification)
            .setContentTitle(localized.getString(R.string.iqama_done_title))
            .setContentText(localized.getString(R.string.iqama_done_text))
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setCategory(NotificationCompat.CATEGORY_REMINDER)
            .setAutoCancel(true)
            .setContentIntent(open)
            .build()
        try {
            NotificationManagerCompat.from(context).notify(8700, notification)
        } catch (e: SecurityException) {
            // Permission revoked.
        }
    }
}
