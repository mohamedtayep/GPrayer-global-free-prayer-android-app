package com.gprayer.app.notify

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import com.gprayer.app.core.Prefs
import com.gprayer.app.widget.PrayerWidgetProvider
import com.gprayer.app.widget.WidgetScheduler

/** Rebuilds every alarm and widget after a reboot, time change or app update. */
class BootReceiver : BroadcastReceiver() {

    override fun onReceive(context: Context, intent: Intent) {
        Prefs.init(context)
        NotificationHelper.ensureChannels(context)
        PrayerAlarmScheduler.reschedule(context)
        com.gprayer.app.core.CountdownNotification.refresh(context)
        WidgetScheduler.ensureTick(context)
        PrayerWidgetProvider.refreshAll(context)
    }
}
