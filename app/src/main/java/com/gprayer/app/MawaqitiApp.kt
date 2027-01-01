package com.gprayer.app

import android.app.Application
import com.gprayer.app.core.Prefs
import com.gprayer.app.notify.NotificationHelper
import com.gprayer.app.notify.PrayerAlarmScheduler
import com.gprayer.app.widget.WidgetScheduler

class MawaqitiApp : Application() {

    override fun onCreate() {
        super.onCreate()
        installCrashLog()
        // Only what the first frame cannot do without: the settings, the prayer-time cache's
        // context, and the digit table. Everything else waits.
        Prefs.init(this)
        com.gprayer.app.core.TimesRepository.attach(this)
        com.gprayer.app.core.Digits.init(this)
        // ترحيل مرة واحدة: أي قيمة إقامة قديمة متخزّنة على شكل أذان (أو "default") بتتحوّل
        // لـ"call" — الإقامة نغمة واحدة بس، ومفيش إقامة بصوت أذان (قرار محمد ٢٨ ديسمبر).
        runCatching {
            val tone = Prefs.iqamaTone
            if (tone != "none" && tone != com.gprayer.app.notify.NotificationHelper.IQAMA_CALL &&
                !tone.startsWith("uri:")
            ) {
                Prefs.iqamaTone = com.gprayer.app.notify.NotificationHelper.IQAMA_CALL
            }
        }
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
            // بند ٣٢: توقيت المدينة بيتحسب هنا بره المين ثريد، فأول شاشة مش بتدفع فك
            // جدول المدن (٤٨ ألف صف) في وش المستخدم.
            runQuietly { Prefs.zone() }
            runQuietly { com.gprayer.app.core.WordMeanings.warm(this) }
            // SPEC: the reader's own tables are read here, behind the first screen, so opening a
            // surah never pays for a parse that could have happened while the reader was typing.
            runQuietly { com.gprayer.app.core.QuranDisplay.warm(this) }
            runQuietly { com.gprayer.app.core.TajweedPack.forContext(this) }
            // SPEC: خريطة مستطيلات الآيات تُقرأ هنا مرة واحدة، مش جوه أول رسمة للصفحة.
            runQuietly { com.gprayer.app.core.MushafRects.warm(this) }
            // كاش الصفحات القديم (١٠٨٠×٢٦١٢) يتمسح قبل أول رسم — الخريطة الجديدة على ١٠٨٠×٢١٦٠.
            runQuietly { com.gprayer.app.core.MushafImages.migrateCache(this) }
            runQuietly { com.gprayer.app.core.TranslationRepository.index(this) }
            // قرار محمد (٢٩ ديسمبر): مصحف النص يتبع لغة الواجهة من أول تشغيل، مش عربي.
            runQuietly { com.gprayer.app.core.TranslationRepository.ensureLanguageTranslation(this) }
        }.apply { isDaemon = true }.start()
    }

    private inline fun runQuietly(block: () -> Unit) {
        try {
            block()
        } catch (e: Exception) {
            // A launch must never fail because a background preparation did.
        }
    }

    /**
     * عيب محمد (٣٠ ديسمبر): أي استثناء جوه شاشة (زي فك صفحة مصحف كبيرة على جهاز صغير) كان
     * بيقفل التطبيق من غير أي أثر نقدر نقراه. السجل ده بيكتب الاستثناء ونوعه في crash.log
     * جوه التطبيق، وبعدها بيسيب المعالج الأصلي يعمل شغله زي ما هو.
     */
    private fun installCrashLog() {
        val previous = Thread.getDefaultUncaughtExceptionHandler()
        Thread.setDefaultUncaughtExceptionHandler { thread, error ->
            runCatching {
                val f = java.io.File(filesDir, "crash.log")
                val line = java.text.SimpleDateFormat("dd-MM HH:mm:ss", java.util.Locale.US).format(java.util.Date()) +
                    " · " + error.javaClass.name + " · " + (error.message ?: "") + " · " +
                    (error.stackTrace.firstOrNull()?.toString() ?: "")
                f.appendText(line + "\n")
                android.util.Log.e("GPrayerCrash", line, error)
            }
            previous?.uncaughtException(thread, error)
        }
    }
}
