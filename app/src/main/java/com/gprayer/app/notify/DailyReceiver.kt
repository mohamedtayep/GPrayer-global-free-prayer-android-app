package com.gprayer.app.notify

import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import com.gprayer.app.R
import com.gprayer.app.core.DailyAyah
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
            if (Prefs.dailyKind == 1) {
                val body = DailyContent.hadithOfDay(context)?.text
                if (!body.isNullOrBlank()) post(context, body)
            } else {
                // SPEC: the user's decision (19 Dec) - the notification carries exactly the ayah
                // the home card carries, from the same Uthmani text with the basmala trimmed.
                // The mushaf is one big bundled file, so it is read off the main thread: a
                // broadcast has ten seconds and the first read is the expensive one.
                val pending = goAsync()
                val app = context.applicationContext
                Thread {
                    try {
                        // The same day the card uses: the reader's own zone, not the phone's.
                        val verse = DailyAyah.get(app, java.time.LocalDate.now(Prefs.zone()))
                        if (verse != null) post(app, verse.text)
                    } catch (e: Exception) {
                        // No readable text means no notification, never a crash.
                    } finally {
                        pending.finish()
                    }
                }.apply { isDaemon = true }.start()
            }
        }
        DailyScheduler.reschedule(context)
    }

    /** One quiet reminder on the shared reminder channel: it never makes a sound. */
    private fun post(context: Context, body: String) {
        val localized = LocaleHelper.localized(context)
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
            .setSmallIcon(R.drawable.ic_notification)
            .setContentTitle(title)
            .setContentText(body.take(300))
            .setStyle(NotificationCompat.BigTextStyle().bigText(body))
            .setPriority(NotificationCompat.PRIORITY_DEFAULT)
            .setAutoCancel(true)
            .setContentIntent(pi)
            .build()
        try {
            NotificationManagerCompat.from(context).notify(3200, notification)
        } catch (e: SecurityException) {
            // Permission revoked.
        }
    }
}
