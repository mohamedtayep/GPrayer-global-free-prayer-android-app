package com.gprayer.app.notify

import android.app.AlarmManager
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.os.Build
import com.gprayer.app.core.Prayer
import com.gprayer.app.core.PrayerMode
import com.gprayer.app.core.Prefs
import com.gprayer.app.widget.PrayerWidgetProvider

class PrayerAlarmReceiver : BroadcastReceiver() {

    companion object {
        const val ACTION_RESTORE_DND = "com.gprayer.app.action.RESTORE_DND"
        private const val SILENT_MINUTES = 10L
        private const val RESTORE_REQUEST = 7001
    }

    override fun onReceive(context: Context, intent: Intent) {
        Prefs.init(context)
        // كل ما صلاة تيجي، الإشعار الدائم ينتقل للصلاة اللي بعدها (عيب محمد ٢٨ ديسمبر:
        // كان بيفضل على الظهر بعد ما يعدّي، والعداد يبقى سالب).
        runCatching { com.gprayer.app.core.CountdownNotification.refresh(context) }
        if (intent.action == ACTION_RESTORE_DND) {
            restoreSound(context)
            return
        }
        if (intent.action != PrayerAlarmScheduler.ACTION_PRAYER_ALARM) return

        val prayer = Prayer.fromKey(intent.getStringExtra(PrayerAlarmScheduler.EXTRA_PRAYER)) ?: return
        val atMillis = intent.getLongExtra(PrayerAlarmScheduler.EXTRA_TIME, System.currentTimeMillis())
        // The reminder fires before the adhan: the notification names the adhan's own time.
        val adhanMillis = intent.getLongExtra(PrayerAlarmScheduler.EXTRA_ADHAN, atMillis)

        // منبّه الإنقاذ: لو الأذان الأساسي مااتسجلش (النظام قتله أو رفضه)، بنشغّل الصوت
        // هنا على نفس المسار اللي بيوصّل تنبيه الاقتراب — وبنسجّل إن الإنقاذ هو اللي أنقذ.
        if (intent.getBooleanExtra(PrayerAlarmScheduler.EXTRA_RESCUE, false)) {
            // بند ١ (مراجعة 3.0.66): المقارنة بوقت الأذان الحقيقي، مش بوقت الإنقاذ.
            val fired = com.gprayer.app.core.RecentLog.playedAdhan(context, prayer.key, adhanMillis)
            if (!fired) {
                // بند ٣(ب): صلاة صامتة أو اهتزاز بس — مفيش أذان يتشغّل، حتى من مسار الإنقاذ.
                if (Prefs.prayerMode(prayer) == PrayerMode.ADHAN) {
                    // بند حرج (٢ يناير): الصوت كله جوه الخدمة (foreground + wake lock لحد
                    // آخر التلاوة). الريسيفر مابيشغّلش صوت بنفسه — بيسلّم للخدمة، ولو
                    // النظام رفض تشغيل الخدمة من الخلفية بنرجع للمشغّل المباشر كآخر حل.
                    runCatching { AdhanService.start(context, prayer, adhanMillis) }
                        .onFailure { runCatching { AdhanService.playDirect(context) } }
                }
                runCatching { NotificationHelper.showAlert(context, prayer, adhanMillis) }
                runCatching {
                    com.gprayer.app.core.RecentLog.push(
                        context,
                        com.gprayer.app.core.RecentLog.Entry(
                            com.gprayer.app.core.RecentLog.KIND_ALARM,
                            prayer.key,
                            adhanMillis.toInt(),
                            prayer.key,
                            "rescue_fired"
                        )
                    )
                }
            }
            rescheduleOffMain(context)
            return
        }

        // الإقامة: «قد قامت الصلاة» بنغمة مختارة، بعد الأذان بالدقايق اللي المستخدم ظبطها.
        if (intent.getBooleanExtra(PrayerAlarmScheduler.EXTRA_IQAMA, false)) {
            // أثر للاختبار (بند محمد ١ يناير): الوقت المتوقع والفعلي من logcat مباشرة.
            android.util.Log.i("GPrayerAlerts", "iqama prayer=" + prayer.key + " at=" + atMillis +
                " now=" + System.currentTimeMillis() + " tone=" + Prefs.iqamaTone)
            // «مرة شغّل صوت الأذان في وقت الإقامة» (عيب محمد ٢٩ ديسمبر): الأذان ملف طويل،
            // ولو الإقامة بعد الأذان بدقايق قليلة الصوت لسه شغال فبيبان كأنه أذان في وقت
            // الإقامة. الإقامة بتوقف الأذان الأول، وبعدها بتشمّل نغمتها هي بس.
            // stopService مسموح من الخلفية على أندرويد ٨+، وstartService كان هيرمي
            // IllegalStateException (الخدمة في المقدمة أصلاً، فالوقوف هو اللي مطلوب).
            runCatching { context.stopService(android.content.Intent(context, AdhanService::class.java)) }
            // الإقامة ليها مفتاحها المستقل: تطلع لو الإشعارات مفعّلة والنغمة مش "none"،
            // حتى لو إشعار الأذان للصلاة دي مقفول (كانت بتتقفل معاه بالغلط).
            if (Prefs.notificationsEnabled && Prefs.iqamaTone != "none") {
                NotificationHelper.showIqama(context, prayer, atMillis)
                // الصوت من المشغّل (القناة صامتة) — «صوت واحد ومفيش صوتين مع بعض».
                if (AlertPlayer.soundAllowed(context, prayer)) {
                    runCatching { AlertPlayer.playIqama(context, Prefs.iqamaTone) }
                } else {
                    AlertPlayer.vibrateIfAsked(context, prayer)
                }
                // أثر للنجاح: بند ٣٢ (١ يناير) — كان مستحيل نعرف الإقامة طلعت ولا لأ.
                runCatching {
                    com.gprayer.app.core.RecentLog.push(
                        context,
                        com.gprayer.app.core.RecentLog.Entry(
                            com.gprayer.app.core.RecentLog.KIND_ALARM,
                            prayer.key,
                            atMillis.toInt(),
                            prayer.key,
                            "iqama_fired"
                        )
                    )
                }
            }
            rescheduleOffMain(context)
            return
        }

        if (intent.getBooleanExtra(PrayerAlarmScheduler.EXTRA_PRE, false)) {
            android.util.Log.i("GPrayerAlerts", "pre prayer=" + prayer.key + " at=" + atMillis +
                " now=" + System.currentTimeMillis() + " minutes=" + Prefs.preAlertMinutes)
            if (Prefs.notificationsEnabled && Prefs.notifyFor(prayer) && Prefs.preAlertMinutes > 0) {
                NotificationHelper.showPreAlert(context, prayer, adhanMillis, Prefs.preAlertMinutes)
            }
            rescheduleOffMain(context)
            return
        }

        if (Prefs.notificationsEnabled && Prefs.notifyFor(prayer)) {
            android.util.Log.i("GPrayerAlerts", "adhan prayer=" + prayer.key + " at=" + atMillis +
                " now=" + System.currentTimeMillis() + " sound=" + Prefs.adhanSound)
            when (Prefs.prayerMode(prayer)) {
                PrayerMode.ADHAN ->
                    if (Prefs.adhanEnabled) {
                        // بلاغ ٣١ ديسمبر: بنسجّل إن الأذان اتنادى فعلاً. قبل كده مفيش أي أثر
                        // للنجاح — فكان مستحيل نعرف أذان رنّ ولا لأ، والمسار الاحتياطي
                        // (AdhanBackupWorker) كان هيعيد الأذان كل مرة.
                        runCatching {
                            com.gprayer.app.core.RecentLog.push(
                                context,
                                com.gprayer.app.core.RecentLog.Entry(
                                    com.gprayer.app.core.RecentLog.KIND_ALARM,
                                    prayer.key,
                                    atMillis.toInt(),
                                    prayer.key,
                                    "adhan_fired"
                                )
                            )
                        }
                        // بند «إشعار الأذان مش ظاهر» (٣١ ديسمبر): الإشعار بقى يطلع دايمًا
                        // مع بدء الخدمة، مش بديل عنها. لو الخدمة ماتت أو النظام رفضها،
                        // المستخدم لسه شايف إشعار الأذان زي ما بيشوف تنبيه الاقتراب.
                        runCatching { NotificationHelper.showAlert(context, prayer, atMillis) }
                        AdhanService.start(context, prayer, atMillis)
                    }
                    else NotificationHelper.showAlert(context, prayer, atMillis, silent = true)
                PrayerMode.VIBRATE -> NotificationHelper.showAlert(context, prayer, atMillis, vibrateOnly = true)
                PrayerMode.SILENT -> NotificationHelper.showAlert(context, prayer, atMillis, silent = true)
            }
            // عيب محمد (٢٩ ديسمبر): كان هنا إشعار أذكار بعد الصلاة بيطلع **لحظة الأذان** ويفتح
            // شاشة قراءة، وفوقه إشعار تاني من AdhkarReminderReceiver بعد الإقامة بالدقائق —
            // يعني إعداد واحد بيطلّع إشعارين. الإشعار الوحيد بقى من AdhkarReminderReceiver
            // (بيفتح المسبحة على مجموعة بعد الصلاة)، ومفيش أي إشعار أذكار في مسار الأذان.
            goQuietForPrayer(context)
        }

        rescheduleOffMain(context)
        PrayerWidgetProvider.refreshAll(context)
    }

    /**
     * Optional: hold the phone quiet for ten minutes when the prayer arrives.
     * Priority mode still lets the adhan itself through, which is the point.
     */
    private fun goQuietForPrayer(context: Context) {
        if (!Prefs.autoSilent) return
        val manager = context.getSystemService(NotificationManager::class.java) ?: return
        if (!manager.isNotificationPolicyAccessGranted) return
        try {
            manager.setInterruptionFilter(NotificationManager.INTERRUPTION_FILTER_PRIORITY)
        } catch (e: Exception) {
            return
        }
        val alarm = context.getSystemService(Context.ALARM_SERVICE) as? AlarmManager ?: return
        val intent = Intent(context, PrayerAlarmReceiver::class.java).setAction(ACTION_RESTORE_DND)
        var flags = PendingIntent.FLAG_UPDATE_CURRENT
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) flags = flags or PendingIntent.FLAG_IMMUTABLE
        val pi = PendingIntent.getBroadcast(context, RESTORE_REQUEST, intent, flags)
        try {
            alarm.set(AlarmManager.RTC, System.currentTimeMillis() + SILENT_MINUTES * 60_000L, pi)
        } catch (e: Exception) {
            // Restore now if the alarm could not be set, so the phone is never left quiet.
            restoreSound(context)
        }
    }

    private fun restoreSound(context: Context) {
        val manager = context.getSystemService(NotificationManager::class.java) ?: return
        if (!manager.isNotificationPolicyAccessGranted) return
        try {
            manager.setInterruptionFilter(NotificationManager.INTERRUPTION_FILTER_ALL)
        } catch (e: Exception) {
            // Nothing to restore.
        }
    }

    /**
     * بند ٧ (مراجعة ٣١ ديسمبر): reschedule() بتبني ٧ أيام × ٥ صلوات منبهات — على المين
     * ثريد جوه onReceive دي ANR. الريسيفر بيرجع على طول والشغل يكمّل في الخلفية.
     */
    private fun rescheduleOffMain(context: Context) {
        Thread {
            // قرار محمد (١ يناير): البوابة — مفيش إعادة جدولة كاملة لو الخطة محدّثة.
            // الريسيفر بينادى الدالة دي بعد كل تنبيه (٣ تنبيهات × ٥ صلوات)، وكل إعادة
            // كانت بتلغي وتعيد جدولة ٦٠ منبّه و٦٠ شغل WorkManager.
            runCatching {
                if (!PrayerAlarmScheduler.isUpToDate(context)) PrayerAlarmScheduler.reschedule(context)
            }
        }.apply { name = "prayer-reschedule"; isDaemon = true }.start()
    }
}
