package com.gprayer.app

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.gprayer.app.core.Prefs
import com.gprayer.app.core.QuranMeta
import com.gprayer.app.core.QuranPages
import com.gprayer.app.core.TranslationRepository
import com.gprayer.app.core.WordMeanings
import com.gprayer.app.notify.NotificationHelper
import com.gprayer.app.notify.PrayerAlarmScheduler
import com.gprayer.app.widget.WidgetScheduler
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * SPEC: the launch is instant - nothing large is parsed on the way to the first screen.
 *
 * This is a cost meter, not a stopwatch on a phone: the numbers are milliseconds measured on
 * the build machine, and they are only good for comparing one part with another and for
 * seeing a part move after it is made lazy. The real launch time is measured on the device.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33])
class StartupCostTest {

    private val context: Context = ApplicationProvider.getApplicationContext()

    private fun cost(label: String, block: () -> Unit): Long {
        val start = System.nanoTime()
        block()
        val ms = (System.nanoTime() - start) / 1_000_000
        println("STARTUP $label = $ms ms")
        return ms
    }

    @Test
    fun whatTheLaunchActuallyPaysFor() {
        cost("Prefs.init") { Prefs.init(context) }
        cost("TimesRepository.attach") { com.gprayer.app.core.TimesRepository.attach(context) }
        cost("NotificationHelper.ensureChannels") { NotificationHelper.ensureChannels(context) }
        cost("PrayerAlarmScheduler.reschedule") { PrayerAlarmScheduler.reschedule(context) }
        cost("Digits.init") { com.gprayer.app.core.Digits.init(context) }
        cost("WidgetScheduler.ensureTick") { WidgetScheduler.ensureTick(context) }
        cost("QuranMeta first read") { QuranMeta.ayahCounts.size }
        cost("QuranPages first pageOf") { QuranPages.pageOf(context, 2, 255) }
        cost("QuranPages first surahOfPage") { QuranPages.surahOfPage(context, 1) }
        cost("TranslationRepository.index") { TranslationRepository.index(context) }
        cost("WordMeanings.title") { WordMeanings.title(context) }
    }
}
