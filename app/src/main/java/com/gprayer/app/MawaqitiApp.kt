package com.gprayer.app

import android.app.Application
import com.gprayer.app.core.Prefs
import com.gprayer.app.notify.NotificationHelper
import com.gprayer.app.notify.PrayerAlarmScheduler
import com.gprayer.app.widget.WidgetScheduler

class MawaqitiApp : Application() {

    override fun onCreate() {
        super.onCreate()
        // Only what the first frame cannot do without: the settings, the prayer-time cache's
        // context, and the digit table. Everything else waits.
        Prefs.init(this)
        com.gprayer.app.core.TimesRepository.attach(this)
        com.gprayer.app.core.Digits.init(this)
        // قرار محمد (٢٨ ديسمبر): لغة الواجهة تتطبّق من نظام الـlocales بتاع appcompat، مش من
        // createConfigurationContext بس — كده الشاشات اللي بتتبني بعدين (وكل النصوص الجديدة)
        // بتتولد باللغة الصح.
        runCatching {
            val tag = com.gprayer.app.core.LocaleHelper.tag()
            val wanted = androidx.core.os.LocaleListCompat.forLanguageTags(tag)
            if (androidx.appcompat.app.AppCompatDelegate.getApplicationLocales() != wanted) {
                androidx.appcompat.app.AppCompatDelegate.setApplicationLocales(wanted)
            }
        }

        // SPEC: the launch is instant — notification channels, the year's alarms, the widget
        // tick and the verse panel's books are all prepared behind the first screen, never in
        // front of it. Each one is independent, so one failing cannot take the others with it.
        Thread {
            runQuietly { NotificationHelper.ensureChannels(this) }
            // SPEC: the alarms are not touched at launch — the main screen asks for them once it
            // is up, and only when the plan actually changed. See MainActivity.refreshAlarmsLater.
            runQuietly { WidgetScheduler.ensureTick(this) }
            runQuietly { com.gprayer.app.notify.OccasionScheduler.reschedule(this) }
            runQuietly { com.gprayer.app.core.WordMeanings.warm(this) }
            // SPEC: the reader's own tables are read here, behind the first screen, so opening a
            // surah never pays for a parse that could have happened while the reader was typing.
            runQuietly { com.gprayer.app.core.QuranDisplay.warm(this) }
            runQuietly { com.gprayer.app.core.TajweedPack.forContext(this) }
            // SPEC: خريطة مستطيلات الآيات تُقرأ هنا مرة واحدة، مش جوه أول رسمة للصفحة.
            runQuietly { com.gprayer.app.core.MushafRects.warm(this) }
            runQuietly { com.gprayer.app.core.TranslationRepository.index(this) }
        }.apply { isDaemon = true }.start()
    }

    private inline fun runQuietly(block: () -> Unit) {
        try {
            block()
        } catch (e: Exception) {
            // A launch must never fail because a background preparation did.
        }
    }
}
