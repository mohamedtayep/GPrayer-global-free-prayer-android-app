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

    /** السبيك: أسبوع متجدد — ٧ أيام × ٥ صلوات × (تنبيه مبكر + أذان + إقامة) = ١٠٥ سقف. */
    private val weekCap = 7 * 5 * 3

    private fun key(alarm: ScheduledAlarm): String {
        val intent = shadowOf(alarm.operation).savedIntent
        val prayer = intent?.getStringExtra(PrayerAlarmScheduler.EXTRA_PRAYER) ?: "?"
        val pre = intent?.getBooleanExtra(PrayerAlarmScheduler.EXTRA_PRE, false) ?: false
        return prayer + "@" + alarm.triggerAtTime + (if (pre) ":pre" else ":adhan")
    }

    @Test
    fun theRollingWeekNeverGrowsPastSevenDaysOfAlarms() {
        PrayerAlarmScheduler.reschedule(context)
        val prayerAlarms = alarms().filter { isPrayerAlarm(it) }
        assertTrue("nothing was scheduled", prayerAlarms.isNotEmpty())
        assertTrue(
            "the alarm table grew past a rolling week: ${prayerAlarms.size} > $weekCap",
            prayerAlarms.size <= weekCap
        )
        // نفس (الصلاة، الوقت، نوع التنبيه) ما يتكررش مرتين — التكرار هو اللي بينفخ الجدول.
        val keys = prayerAlarms.map { key(it) }
        assertEquals("the same prayer was scheduled twice for the same moment", keys.size, keys.toSet().size)
        // وإعادة الجدولة ما تضيفش أسبوع تاني فوق اللي موجود.
        PrayerAlarmScheduler.reschedule(context)
        val again = alarms().count { isPrayerAlarm(it) }
        assertTrue("rescheduling stacked a second week: $again > $weekCap", again <= weekCap)
    }

    @Test
    fun earlyRemindersDoNotStackUpForEveryDay() {
        PrayerAlarmScheduler.reschedule(context)
        val preAlerts = alarms().filter { alarm ->
            isPrayerAlarm(alarm) &&
                shadowOf(alarm.operation).savedIntent
                    ?.getBooleanExtra(PrayerAlarmScheduler.EXTRA_PRE, false) == true
        }
        // تنبيه مبكر واحد لكل صلاة في كل يوم من أيام الأسبوع = ٣٥ كحد أقصى.
        assertTrue(
            "early reminders were scheduled past one rolling week: ${preAlerts.size} > 35",
            preAlerts.size <= 35
        )
        val keys = preAlerts.map { key(it) }
        assertEquals("the same early reminder was scheduled twice", keys.size, keys.toSet().size)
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
