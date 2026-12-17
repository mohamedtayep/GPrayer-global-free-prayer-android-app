package com.gprayer.app

import android.app.AlarmManager
import android.app.ForegroundServiceStartNotAllowedException
import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.gprayer.app.core.Prefs
import com.gprayer.app.core.Prayer
import com.gprayer.app.notify.AdhanService
import com.gprayer.app.notify.PrayerAlarmScheduler
import com.gprayer.app.notify.RenewReceiver
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowAlarmManager.ScheduledAlarm

/**
 * SPEC: day 1 — the alarm path itself.
 *
 * The adhan is the whole point of the app, so the alarm table is checked directly:
 * a rolling seven days, alarm-clock alarms for the five prayers, at most one day of
 * early reminders, and a nightly renewal that re-arms itself.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33])
class Day1AlarmPathTest {

    private lateinit var context: Context

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
        Prefs.init(context)
        Prefs.notificationsEnabled = true
        Prefs.preAlertMinutes = 10
        for (prayer in Prayer.five) Prefs.setNotifyFor(prayer, true)
    }

    private fun alarms(): List<ScheduledAlarm> {
        val manager = context.getSystemService(Context.ALARM_SERVICE) as AlarmManager
        return shadowOf(manager).scheduledAlarms
    }

    private fun isPrayerAlarm(alarm: ScheduledAlarm): Boolean =
        alarm.operation != null &&
            shadowOf(alarm.operation).savedIntent?.action == PrayerAlarmScheduler.ACTION_PRAYER_ALARM

    @Test
    fun theFivePrayersRideOnAlarmClockAlarms() {
        PrayerAlarmScheduler.reschedule(context)
        val clockAlarms = alarms().filter { isPrayerAlarm(it) && it.alarmClockInfo != null }
        assertTrue("no alarm-clock alarm was scheduled at all", clockAlarms.isNotEmpty())
        assertTrue(
            "fewer than five days of alarm-clock alarms: ${clockAlarms.size}",
            clockAlarms.size >= 25
        )
    }

    @Test
    fun theRollingWeekStaysUnderFortyAlarms() {
        PrayerAlarmScheduler.reschedule(context)
        val prayerAlarms = alarms().count { isPrayerAlarm(it) }
        assertTrue("nothing was scheduled", prayerAlarms > 0)
        assertTrue("the alarm table grew past a week: $prayerAlarms alarms", prayerAlarms <= 40)
    }

    @Test
    fun earlyRemindersDoNotStackUpForEveryDay() {
        PrayerAlarmScheduler.reschedule(context)
        val preAlerts = alarms().filter { isPrayerAlarm(it) && it.alarmClockInfo == null }
        assertTrue("early reminders were scheduled for the whole week: ${preAlerts.size}", preAlerts.size <= 5)
    }

    @Test
    fun theNightlyRenewalIsArmedAndPointsAtTheRenewReceiver() {
        PrayerAlarmScheduler.reschedule(context)
        val renewal = alarms().any { alarm ->
            alarm.operation != null &&
                shadowOf(alarm.operation).savedIntent?.component?.className == RenewReceiver::class.java.name
        }
        assertTrue("the 00:05 renewal alarm is missing", renewal)
    }

    @Test
    fun reschedulingTwiceDoesNotGrowTheTable() {
        PrayerAlarmScheduler.reschedule(context)
        val first = alarms().size
        PrayerAlarmScheduler.reschedule(context)
        assertEquals("rescheduling stacked duplicate alarms", first, alarms().size)
    }

    @Test
    fun onlyThePlatformRefusalIsTreatedAsARefusal() {
        assertFalse(AdhanService.isForegroundStartRefused(RuntimeException("boom")))
        assertTrue(AdhanService.isForegroundStartRefused(ForegroundServiceStartNotAllowedException("refused")))
    }
}
