package com.gprayer.app

import android.app.AlarmManager
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import androidx.test.core.app.ApplicationProvider
import com.gprayer.app.core.Prayer
import com.gprayer.app.core.Prefs
import com.gprayer.app.notify.NotificationHelper
import com.gprayer.app.notify.PrayerAlarmReceiver
import com.gprayer.app.notify.PrayerAlarmScheduler
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

/**
 * SPEC: the early reminder is a real alarm of its own, on a channel that is allowed to show,
 * and firing it puts a notification in the shade. This walks the whole path: schedule,
 * fire, notification.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33])
class PreAlertTest {

    private fun context(): Context {
        val context = ApplicationProvider.getApplicationContext<Context>()
        Prefs.init(context)
        Prefs.notificationsEnabled = true
        Prefs.preAlertMinutes = 15
        Prayer.five.forEach { Prefs.setNotifyFor(it, true) }
        return context
    }

    private fun preAlarms(context: Context): List<Pair<Long, Intent>> {
        val manager = context.getSystemService(Context.ALARM_SERVICE) as AlarmManager
        val out = ArrayList<Pair<Long, Intent>>()
        for (alarm in shadowOf(manager).scheduledAlarms) {
            val intent = shadowOf(alarm.operation).savedIntent ?: continue
            if (!intent.getBooleanExtra(PrayerAlarmScheduler.EXTRA_PRE, false)) continue
            out.add(alarm.triggerAtTime to intent)
        }
        return out
    }

    @Test
    fun theEarlyReminderIsScheduledOnItsOwnAlarm() {
        val context = context()
        NotificationHelper.ensureChannels(context)
        PrayerAlarmScheduler.reschedule(context)

        val alarms = preAlarms(context)
        assertTrue("no early-reminder alarm was scheduled at all", alarms.isNotEmpty())

        val (trigger, intent) = alarms.first()
        val prayer = Prayer.fromKey(intent.getStringExtra(PrayerAlarmScheduler.EXTRA_PRAYER))
        assertNotNull("the early alarm does not name its prayer", prayer)
        val adhan = com.gprayer.app.core.TimesRepository.day(java.time.LocalDate.now())
            .at(prayer!!).toInstant().toEpochMilli()
        assertEquals("the early alarm is not 15 minutes before the adhan",
            15L * 60L * 1000L, adhan - trigger)
        assertTrue("the early alarm is in the past", trigger > System.currentTimeMillis())
    }

    /** The bug that made the switch silent: a reminder sharing a code with another alarm. */
    @Test
    fun everyScheduledAlarmHasItsOwnRequestCode() {
        val context = context()
        NotificationHelper.ensureChannels(context)
        PrayerAlarmScheduler.reschedule(context)

        val manager = context.getSystemService(Context.ALARM_SERVICE) as AlarmManager
        val codes = ArrayList<Int>()
        for (alarm in shadowOf(manager).scheduledAlarms) {
            val intent = shadowOf(alarm.operation).savedIntent ?: continue
            if (intent.component?.className != PrayerAlarmReceiver::class.java.name) continue
            codes.add(alarm.operation.hashCode())
        }
        // A reminder used to land on the request code of a day-five alarm, so the later set
        // replaced it and the reminder never fired. No two alarms may share one now.
        assertEquals("two alarms share one request code: $codes", codes.size, codes.toSet().size)
    }

    @Test
    fun firingTheEarlyReminderPostsANotificationOnAnAllowedChannel() {
        val context = context()
        NotificationHelper.ensureChannels(context)
        PrayerAlarmScheduler.reschedule(context)

        val alarms = preAlarms(context)
        assertTrue("nothing to fire", alarms.isNotEmpty())
        val intent = alarms.first().second

        PrayerAlarmReceiver().onReceive(context, intent)

        val manager = context.getSystemService(NotificationManager::class.java)
        val shadow = shadowOf(manager)
        val posted = shadow.allNotifications
        assertTrue("the early reminder posted no notification", posted.isNotEmpty())

        val notification = posted.last()
        assertEquals(NotificationHelper.CHANNEL_PRE_ALERT, notification.channelId)

        val channel = manager.getNotificationChannel(NotificationHelper.CHANNEL_PRE_ALERT)
        assertNotNull("the early reminder's channel does not exist", channel)
        // SPEC: it has to be seen. DEFAULT is a banner with no sound; LOW would be silent.
        assertEquals(
            "the early reminder must show a banner, not a silent line",
            NotificationManager.IMPORTANCE_DEFAULT,
            channel!!.importance
        )
    }

    @Test
    fun aMissingNotificationPermissionStopsItQuietlyInsteadOfCrashing() {
        val context = context()
        NotificationHelper.ensureChannels(context)
        PrayerAlarmScheduler.reschedule(context)
        val manager = context.getSystemService(NotificationManager::class.java)
        shadowOf(manager).setNotificationsEnabled(false)

        val alarms = preAlarms(context)
        assertTrue("nothing to fire", alarms.isNotEmpty())
        PrayerAlarmReceiver().onReceive(context, alarms.first().second)

        assertTrue(
            "with notifications off nothing should be posted",
            shadowOf(manager).allNotifications.isEmpty()
        )
    }
}
