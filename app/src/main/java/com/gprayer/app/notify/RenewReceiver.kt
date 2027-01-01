package com.gprayer.app.notify

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import com.gprayer.app.core.DailyScheduler
import com.gprayer.app.core.Prefs
import com.gprayer.app.widget.Widgets

/**
 * SPEC: day 1 — the nightly 00:05 renewal. It rebuilds the rolling alarm window,
 * re-arms itself, and refreshes the widget so a phone that is never opened still
 * hears every adhan.
 */
class RenewReceiver : BroadcastReceiver() {

    override fun onReceive(context: Context, intent: Intent) {
        Prefs.init(context)
        NotificationHelper.ensureChannels(context)
        // بند ٧: نفس السبب — إعادة التسليح اليومية بتتنقل للخلفية.
        Thread {
            runCatching {
                PrayerAlarmScheduler.reschedule(context)
                DailyScheduler.reschedule(context)
                Widgets.refreshAll(context)
            }
        }.apply { name = "renew"; isDaemon = true }.start()
    }
}
