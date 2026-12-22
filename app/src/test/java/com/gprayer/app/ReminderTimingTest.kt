package com.gprayer.app

import android.app.NotificationManager
import android.content.Context
import android.content.Intent
import androidx.test.core.app.ApplicationProvider
import com.gprayer.app.core.CalcMethod
import com.gprayer.app.core.Prayer
import com.gprayer.app.core.Prefs
import com.gprayer.app.core.TimesRepository
import com.gprayer.app.notify.ReminderReceiver
import com.gprayer.app.notify.ReminderScheduler
import com.gprayer.app.ui.TasbihActivity
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

/** The morning adhkar follow fajr, the evening adhkar follow asr, and both land on the tasbih. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33], qualifiers = "ar-rEG-w411dp-h891dp-xxhdpi")
class ReminderTimingTest {

    private fun prepare(): Context {
        val context = ApplicationProvider.getApplicationContext<Context>()
        Prefs.init(context)
        Prefs.city = "القاهرة"
        Prefs.cityManual = true
        Prefs.hasLocation = false
        Prefs.lat = 30.0444
        Prefs.lon = 31.2357
        Prefs.method = CalcMethod.EGYPTIAN
        Prefs.methodPickedByHand = true
        Prefs.language = "ar"
        Prefs.notificationsEnabled = true
        Prefs.adhkarRemindersOn = true
        return context
    }

    @Test
    fun theMorningReminderFollowsFajrAndTheEveningFollowsAsr() {
        val context = prepare()
        val upcoming = ReminderScheduler.upcoming(context).toMap()
        val morning = upcoming[ReminderScheduler.MORNING]!!
        val evening = upcoming[ReminderScheduler.EVENING]!!
        val fajr = TimesRepository.day(morning.toLocalDate()).at(Prayer.FAJR).plusMinutes(20)
        val asr = TimesRepository.day(evening.toLocalDate()).at(Prayer.ASR).plusMinutes(20)
        assertEquals(fajr.toInstant(), morning.toInstant())
        assertEquals(asr.toInstant(), evening.toInstant())
    }

    @Test
    fun theMorningReminderOpensTheMorningSet() {
        val context = prepare()
        val intent = Intent(context, ReminderReceiver::class.java)
            .putExtra(ReminderScheduler.EXTRA_KIND, ReminderScheduler.MORNING)
        ReminderReceiver().onReceive(context, intent)
        val manager = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        val posted = shadowOf(manager).allNotifications
        assertTrue("no reminder posted", posted.isNotEmpty())
        val saved = shadowOf(posted.last().contentIntent).savedIntent
        assertEquals(TasbihActivity::class.java.name, saved.component?.className)
        assertEquals(1, saved.getIntExtra(TasbihActivity.EXTRA_GROUP, -1))
    }
}
