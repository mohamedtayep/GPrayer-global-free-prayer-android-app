package com.gprayer.app.notify

import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.os.Build
import com.gprayer.app.R
import com.gprayer.app.core.LocaleHelper
import com.gprayer.app.core.Prefs
import com.gprayer.app.ui.MainActivity
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat

/** Fires one quiet reminder, then puts itself back on the calendar. */
class ReminderReceiver : BroadcastReceiver() {

    override fun onReceive(context: Context, intent: Intent) {
        Prefs.init(context)
        val kind = intent.getIntExtra(ReminderScheduler.EXTRA_KIND, 0)
        if (kind == 0) return
        // الجمعة/الاثنين/الخميس: لو تنبيه المناسبة دمج سطره امبارح بالليل، مفيش إشعار تاني
        if (kind == ReminderScheduler.FRIDAY || kind == ReminderScheduler.FAST_MONDAY ||
            kind == ReminderScheduler.FAST_THURSDAY
        ) {
            val today = java.time.LocalDate.now(Prefs.zone()).toString()
            if (Prefs.foldedWeeklyDay == today) return
        }
        // قرار محمد (٣٠ ديسمبر): مفيش إشعارين لنفس الحاجة. «صليت؟ اقرا أذكار بعد الصلاة»
        // (kind ١٠–١٤) و«أذكار بعد الصلاة» (AdhkarReminderReceiver، معرّف ٣٣٠٠) بيطلقوا
        // الاتنين بعد الصلاة وبيتكلموا عن نفس الحاجة. لو إعداد الأذكار بعد الصلاة شغال،
        // هو المسار الوحيد اللي بيبعت، والتاني بيسكت — زي foldedWeeklyDay بالظبط.
        if (kind in ReminderScheduler.PRAYED_BASE until ReminderScheduler.PRAYED_BASE + 5 &&
            Prefs.adhkarAfterPrayer
        ) return
        // قرار محمد (٣٠ ديسمبر): «الورد اليومي» و«تذكير الختمة» نفس المعنى — لو الاتنين
        // مفتوحين، إشعار الختمة هو اللي يطلع (فيه تقدم الخطة وأزرار تم القراءة/تأجيل)،
        // والورد بيسكت. لو واحد بس مفتوح، بيطلع لوحده عادي.
        // الشرط الكامل: إشعار الختمة بيطلع فعلًا بس لو فيه خطة ختمة محفوظة (dailyAyahs > 0).
        // لو الإعداد مفتوح ومفيش خطة، الختمة مش هتطلع — فالورد يطلع عادي ومحدش يفضل ساكت.
        if (kind == ReminderScheduler.WARD && Prefs.khatmaReminderOn &&
            Prefs.khatmaReminderHour >= 0 &&
            runCatching { com.gprayer.app.core.KhatmaScheduler.dailyAyahs(context) }.getOrDefault(0) > 0
        ) return
        if (Prefs.notificationsEnabled && NotificationHelper.canNotify(context)) {
            val localized = LocaleHelper.localized(context)
            val title = when (kind) {
                ReminderScheduler.MORNING -> localized.getString(R.string.reminder_morning_title)
                ReminderScheduler.EVENING -> localized.getString(R.string.reminder_evening_title)
                ReminderScheduler.FRIDAY -> localized.getString(R.string.reminder_friday_title)
                ReminderScheduler.FAST_MONDAY -> localized.getString(R.string.reminder_fast_monday_title)
                ReminderScheduler.FAST_THURSDAY -> localized.getString(R.string.reminder_fast_thursday_title)
                ReminderScheduler.WARD -> localized.getString(R.string.reminder_ward_title)
                ReminderScheduler.WHITE_EVE -> localized.getString(R.string.reminder_white_eve_title)
                ReminderScheduler.WHITE_DAY -> localized.getString(R.string.reminder_white_day_title)
                in ReminderScheduler.PRAYED_BASE until ReminderScheduler.PRAYED_BASE + 5 ->
                    localized.getString(
                        R.string.reminder_prayed_title,
                        localized.getString(
                            com.gprayer.app.core.Prayer.five[kind - ReminderScheduler.PRAYED_BASE].labelRes
                        )
                    )
                else -> return
            }
            val body = when (kind) {
                ReminderScheduler.MORNING -> localized.getString(R.string.reminder_morning_body)
                ReminderScheduler.EVENING -> localized.getString(R.string.reminder_evening_body)
                ReminderScheduler.FRIDAY -> localized.getString(R.string.reminder_friday_body)
                ReminderScheduler.FAST_MONDAY -> localized.getString(R.string.reminder_fast_body)
                ReminderScheduler.FAST_THURSDAY -> localized.getString(R.string.reminder_fast_body)
                ReminderScheduler.WARD -> localized.getString(R.string.reminder_ward_body)
                ReminderScheduler.WHITE_EVE -> localized.getString(R.string.reminder_white_eve_body)
                ReminderScheduler.WHITE_DAY -> localized.getString(R.string.reminder_white_day_body)
                in ReminderScheduler.PRAYED_BASE until ReminderScheduler.PRAYED_BASE + 5 ->
                    localized.getString(R.string.reminder_prayed_body)
                else -> ""
            }
            // SPEC: the morning and evening reminders open the tasbih on their own set, not the
            // home screen - the reminder is about the adhkar, so it lands on the adhkar.
            val open = if (kind == ReminderScheduler.MORNING || kind == ReminderScheduler.EVENING) {
                Intent(context, com.gprayer.app.ui.TasbihActivity::class.java).apply {
                    flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
                    putExtra(
                        com.gprayer.app.ui.TasbihActivity.EXTRA_GROUP,
                        if (kind == ReminderScheduler.MORNING) 0 else 1
                    )
                }
            } else {
                Intent(context, MainActivity::class.java).apply {
                    flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
                }
            }
            var flags = PendingIntent.FLAG_UPDATE_CURRENT
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) flags = flags or PendingIntent.FLAG_IMMUTABLE
            val pi = PendingIntent.getActivity(context, 8400 + kind, open, flags)
            val notification = NotificationCompat.Builder(context, NotificationHelper.CHANNEL_REMINDER)
                .setSmallIcon(R.drawable.ic_stat_gprayer)
                .setLargeIcon(NotificationHelper.largeIcon(context))
                .setContentTitle(title)
                .setContentText(body)
                .setStyle(NotificationCompat.BigTextStyle().bigText(body))
                .setPriority(NotificationCompat.PRIORITY_DEFAULT)
                .setAutoCancel(true)
                .setContentIntent(pi)
                .build()
            try {
                NotificationManagerCompat.from(context).notify(1200 + kind, notification)
            } catch (e: SecurityException) {
                // Permission revoked between the check and the call.
            }
        }
        ReminderScheduler.reschedule(context)
    }
}
