package com.gprayer.app

import android.app.Application
import com.gprayer.app.core.MushafAutoDownload
import com.gprayer.app.core.Prefs
import com.gprayer.app.notify.NotificationHelper
import com.gprayer.app.notify.PrayerAlarmScheduler
import com.gprayer.app.widget.WidgetScheduler

class MawaqitiApp : Application() {

    override fun onCreate() {
        super.onCreate()
        Prefs.init(this)
        NotificationHelper.ensureChannels(this)
        PrayerAlarmScheduler.reschedule(this)
        WidgetScheduler.ensureTick(this)
        // The mushaf pages start coming down on their own, and pick up again when the
        // connection returns, so nobody has to sit and watch a progress bar.
        MushafAutoDownload.watch(this)
        MushafAutoDownload.maybeStart(this)
    }
}
