package com.gprayer.app.core

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import com.gprayer.app.R
import com.gprayer.app.ui.MainActivity
import java.time.Duration
import java.time.ZonedDateTime

/**
 * The countdown to the next prayer, as a standing notification.
 *
 * The counting is the system's: the notification carries the moment the prayer starts and
 * a Chronometer, so the lock screen shows a live timer without the app running a service,
 * waking up every minute, or showing anything over the lock screen. There is no full screen
 * intent and no activity on the lock screen - the notification is the whole surface.
 *
 * SPEC: day 2 - countdown that keeps time on the lock screen, with no full screen intent.
 */
object CountdownNotification {

    private const val CHANNEL = "prayer_countdown"
    private const val ID = 3200
    private const val K_ON = "countdown_on"

    fun enabled(context: Context): Boolean {
        Prefs.init(context)
        return Prefs.cache().getBoolean(K_ON, false)
    }

    fun setEnabled(context: Context, on: Boolean) {
        Prefs.init(context)
        Prefs.cache().edit().putBoolean(K_ON, on).apply()
        refresh(context)
    }

    /** Posts the countdown again, or takes it away when it is off. Safe to call any time. */
    fun refresh(context: Context) {
        Prefs.init(context)
        val manager = NotificationManagerCompat.from(context)
        if (!enabled(context)) {
            manager.cancel(ID)
            return
        }
        val next = try {
            TimesRepository.next()
        } catch (e: Exception) {
            return
        }
        val name = context.getString(next.prayer.labelRes)
        val clock = Formats.time(next.at, context)
        // عيب محمد (٢٨ ديسمبر): الإشعار فضل على «الظهر بعد» بعد ما الظهر عدّى، والعداد رجع
        // بالسالب (-4:39:49). السبب إن الإشعار كان بيتحسب مرة واحدة ومش بيتجدد، والوقت اللي
        // فات بيتحسب كـcountdown فيبقى سالب. دلوقتي: لو الوقت عدّى بنقول «حان وقت …» من غير
        // عدّاد، ولو لسه جاي بنعرض العدّاد للصلاة الجاية.
        val now = ZonedDateTime.now(Prefs.zone())
        val passed = !next.at.isAfter(now)
        ensureChannel(context)
        val builder = NotificationCompat.Builder(context, CHANNEL)
            .setSmallIcon(R.drawable.ic_notification)
            .setContentTitle(
                if (passed) context.getString(R.string.countdown_now, name)
                else context.getString(R.string.countdown_title, name)
            )
            .setContentText(context.getString(R.string.countdown_text, clock))
        val notification = builder
            .setWhen(next.at.toInstant().toEpochMilli())
            .setUsesChronometer(!passed)
            .setChronometerCountDown(!passed)
            .setShowWhen(true)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setVisibility(NotificationCompat.VISIBILITY_PUBLIC)
            .setPriority(NotificationCompat.PRIORITY_LOW)
            .setCategory(Notification.CATEGORY_STATUS)
            .setContentIntent(openApp(context))
            .build()
        try {
            manager.notify(ID, notification)
        } catch (e: SecurityException) {
            // Notification permission was taken away; nothing to show.
        }
    }

    fun cancel(context: Context) {
        NotificationManagerCompat.from(context).cancel(ID)
    }

    /** What is left until the next prayer, as the tile and the screen write it. */
    fun remainingText(context: Context): String {
        val next = try {
            TimesRepository.next()
        } catch (e: Exception) {
            return ""
        }
        val left = Duration.between(ZonedDateTime.now(Prefs.zone()), next.at)
        return Formats.countdown(left)
    }

    private fun openApp(context: Context): PendingIntent {
        val intent = Intent(context, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
        }
        var flags = PendingIntent.FLAG_UPDATE_CURRENT
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) flags = flags or PendingIntent.FLAG_IMMUTABLE
        return PendingIntent.getActivity(context, 3201, intent, flags)
    }

    private fun ensureChannel(context: Context) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return
        val manager = context.getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager ?: return
        if (manager.getNotificationChannel(CHANNEL) != null) return
        val channel = NotificationChannel(
            CHANNEL,
            context.getString(R.string.countdown_channel),
            NotificationManager.IMPORTANCE_LOW
        ).apply {
            description = context.getString(R.string.countdown_channel_desc)
            setShowBadge(false)
            enableVibration(false)
            setSound(null, null)
            lockscreenVisibility = Notification.VISIBILITY_PUBLIC
        }
        manager.createNotificationChannel(channel)
    }
}
