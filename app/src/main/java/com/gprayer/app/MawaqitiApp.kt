package com.gprayer.app

import android.app.Application
import com.gprayer.app.core.Prefs
import com.gprayer.app.notify.NotificationHelper
import com.gprayer.app.notify.PrayerAlarmScheduler
import com.gprayer.app.widget.WidgetScheduler

class MawaqitiApp : Application() {

    override fun onCreate() {
        super.onCreate()
        Prefs.init(this)
        com.gprayer.app.core.TimesRepository.attach(this)
        NotificationHelper.ensureChannels(this)
        PrayerAlarmScheduler.reschedule(this)
        com.gprayer.app.core.Digits.init(this)
        WidgetScheduler.ensureTick(this)
    }
}
