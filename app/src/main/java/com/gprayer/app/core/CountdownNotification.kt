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
        // بند ٣٦: الإشعار الدايم كان بيتجاهل المفتاح الرئيسي.
        if (!enabled(context) || !Prefs.notificationsEnabled) {
            manager.cancel(ID)
            return
        }
        val next = try {
            TimesRepository.next()
        } catch (e: Exception) {
            return
        }
        // قرار المستخدم (٢٨ ديسمبر): السطر الأساسي هو **الوقت المتبقي** للصلاة الجاية مع اسمها
        // ووقتها، مش وقت الأذان بس. والعدّاد بيتجدد مع كل صلاة وعند فتح التطبيق، فمستحيل يبان
        // سالب. لو الصلاة عدّت، بنحسب اللي بعدها فورًا — مفيش حالة «حان وقت» واقفة.
        var upcoming = next
        val now = ZonedDateTime.now(Prefs.zone())
        if (!upcoming.at.isAfter(now)) {
            upcoming = try {
                TimesRepository.next(now.plusSeconds(90))
            } catch (e: Exception) {
                upcoming
            }
        }
        // لغة التطبيق المختارة، مش لغة نظام الموبايل: كل نص في الإشعار الدايم بيتبني من
        // context ملفوف بالـlocale بتاع التطبيق (زي باقي الـreceivers).
        val loc = LocaleHelper.localized(context)
        val name = loc.getString(upcoming.prayer.labelRes)
        val clock = Formats.time(upcoming.at, context)
        ensureChannel(loc)
        val notification = NotificationCompat.Builder(context, CHANNEL)
            .setSmallIcon(R.drawable.ic_notification)
            // قرار المستخدم (٢٨ ديسمبر): عدّاد واحد بس — الـchronometer الحي هو اللي
            // بيعرض الوقت المتبقي، والعنوان اسم الصلاة + وقت الأذان من غير نص متجمد.
            .setContentTitle(loc.getString(R.string.countdown_title_prayer, name, clock))
            .setContentText(loc.getString(R.string.countdown_text, clock))
            .setWhen(upcoming.at.toInstant().toEpochMilli())
            .setUsesChronometer(true)
            .setChronometerCountDown(true)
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
        // تحديث عند وقت الصلاة الجاية نفسها: حتى لو إشعارات الأذان مقفولة، الإشعار الدائم
        // بيتجدد لوحده من غير ما التطبيق يتفتح (طلب المستخدم ٢٨ ديسمبر).
        scheduleNextRefresh(context, upcoming.at.toInstant().toEpochMilli() + 3_000L)
    }

    /** منبّه دقيق عند وقت الصلاة الجاية يعيد بناء الإشعار للصلاة اللي بعدها. */
    private fun scheduleNextRefresh(context: Context, atMillis: Long) {
        val manager = context.getSystemService(Context.ALARM_SERVICE) as? android.app.AlarmManager ?: return
        val intent = Intent(context, com.gprayer.app.notify.BootReceiver::class.java).apply {
            action = "com.gprayer.app.action.COUNTDOWN_REFRESH"
        }
        var flags = PendingIntent.FLAG_UPDATE_CURRENT
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) flags = flags or PendingIntent.FLAG_IMMUTABLE
        val pending = PendingIntent.getBroadcast(context, 3202, intent, flags)
        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S && !manager.canScheduleExactAlarms()) {
                manager.setAndAllowWhileIdle(android.app.AlarmManager.RTC_WAKEUP, atMillis, pending)
            } else {
                manager.setExactAndAllowWhileIdle(android.app.AlarmManager.RTC_WAKEUP, atMillis, pending)
            }
        } catch (e: Exception) {
            // بلا صلاحية المنبهات الدقيقة: الإشعار هيتصلح عند أول فتح للتطبيق أو أول صلاة.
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
        val wantedName = context.getString(R.string.countdown_channel)
        val wantedDesc = context.getString(R.string.countdown_channel_desc)
        val existing = manager.getNotificationChannel(CHANNEL)
        if (existing != null) {
            // القناة بتتحفظ بأول اسم اتcreateت بيه؛ لو لغة التطبيق اتغيرت بنعيد تسميتها.
            if (existing.name?.toString() != wantedName) {
                existing.name = wantedName
                existing.description = wantedDesc
                manager.createNotificationChannel(existing)
            }
            return
        }
        val channel = NotificationChannel(
            CHANNEL,
            wantedName,
            NotificationManager.IMPORTANCE_LOW
        ).apply {
            description = wantedDesc
            setShowBadge(false)
            enableVibration(false)
            setSound(null, null)
            lockscreenVisibility = Notification.VISIBILITY_PUBLIC
        }
        manager.createNotificationChannel(channel)
    }
}
