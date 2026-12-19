package com.gprayer.app.notify

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import com.gprayer.app.core.Prefs

/** Posts one notification when today really is the occasion, and nothing on other days. */
class OccasionReceiver : BroadcastReceiver() {

    override fun onReceive(context: Context, intent: Intent) {
        Prefs.init(context)
        if (!Prefs.notificationsEnabled) return
        val occasion = intent.getStringExtra(OccasionScheduler.EXTRA_OCCASION) ?: return
        if (!Prefs.occasionOn(occasion)) return
        if (!OccasionScheduler.isToday(occasion)) return
        NotificationHelper.postOccasion(context, occasion)
    }
}
