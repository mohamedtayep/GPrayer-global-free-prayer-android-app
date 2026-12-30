package com.gprayer.app.notify

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import com.gprayer.app.core.Prefs
import com.gprayer.app.widget.PrayerWidgetProvider
import com.gprayer.app.widget.WidgetScheduler

/**
 * Rebuilds every alarm and widget after a reboot, a time change or an app update.
 *
 * SPEC: this runs off the main thread. Thirty-odd alarms plus a widget render in a broadcast's
 * ten seconds is exactly how a phone meets its first ANR right after a restart.
 */
class BootReceiver : BroadcastReceiver() {

    override fun onReceive(context: Context, intent: Intent) {
        val pending = goAsync()
        val app = context.applicationContext
        Thread {
            try {
                Prefs.init(app)
                runQuietly { NotificationHelper.ensureChannels(app) }
                runQuietly { PrayerAlarmScheduler.reschedule(app) }
                // بند ٢٠: منبّهات المناسبات ماكانتش بتتعاد بعد الريستارت، فتضيع لحد ما
                // المستخدم يفتح الإعدادات. بقت جزء من إعادة البناء زي أي منبّه تاني.
                runQuietly { OccasionScheduler.reschedule(app) }
                runQuietly { com.gprayer.app.core.CountdownNotification.refresh(app) }
                runQuietly { WidgetScheduler.ensureTick(app) }
                runQuietly { PrayerWidgetProvider.refreshAll(app) }
            } finally {
                pending.finish()
            }
        }.apply { isDaemon = true }.start()
    }

    private inline fun runQuietly(block: () -> Unit) {
        try {
            block()
        } catch (e: Exception) {
            // One failed rebuild must not stop the others; the next launch tries again.
        }
    }
}
