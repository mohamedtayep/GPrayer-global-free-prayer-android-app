package com.gprayer.app.notify

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import com.gprayer.app.R
import com.gprayer.app.core.LocaleHelper
import com.gprayer.app.core.Prefs
import java.time.LocalDate

/**
 * Posts one notification the evening before the occasion, and nothing on other days.
 * ولو المناسبة وقعت جمعة أو اثنين أو خميس، الإشعار بيتدمج مع تنبيه اليوم ده في إشعار واحد.
 */
class OccasionReceiver : BroadcastReceiver() {

    override fun onReceive(context: Context, intent: Intent) {
        Prefs.init(context)
        if (!Prefs.notificationsEnabled) return
        val occasion = intent.getStringExtra(OccasionScheduler.EXTRA_OCCASION) ?: return
        if (!Prefs.occasionOn(occasion)) return
        val zone = Prefs.zone()
        val tomorrow = LocalDate.now(zone).plusDays(1)
        if (!OccasionScheduler.isToday(occasion, tomorrow)) return
        val localized = LocaleHelper.localized(context)
        val extra = when (tomorrow.dayOfWeek) {
            java.time.DayOfWeek.FRIDAY ->
                if (Prefs.fridayReminderOn) localized.getString(R.string.reminder_friday_body) else null
            java.time.DayOfWeek.MONDAY, java.time.DayOfWeek.THURSDAY ->
                if (Prefs.mondayThursdayOn) localized.getString(R.string.reminder_fast_body) else null
            else -> null
        }
        if (extra != null) Prefs.foldedWeeklyDay = tomorrow.toString()
        NotificationHelper.postOccasion(context, occasion, extra)
    }
}
