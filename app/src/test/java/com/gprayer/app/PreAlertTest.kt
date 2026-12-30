package com.gprayer.app

import android.app.NotificationManager
import android.content.Context
import android.content.Intent
import androidx.test.core.app.ApplicationProvider
import com.gprayer.app.core.Prayer
import com.gprayer.app.core.Prefs
import com.gprayer.app.core.TimesRepository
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
import java.time.ZonedDateTime

/**
 * SPEC: the early reminder is a real alarm of its own, on a channel that is allowed to show,
 * and firing it puts a notification in the shade.
 *
 * The clock is supplied, never read: a test that asks for "today's next prayer" passes in the
 * morning and fails after Isha, which is exactly how a green suite hides a broken feature.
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

    /** Just after midnight, so every prayer of the day is still ahead. */
    private fun earlyMorning(): ZonedDateTime =
        ZonedDateTime.now(Prefs.zone()).withHour(0).withMinute(10).withSecond(0).withNano(0)

    private fun reminderIntent(context: Context, alarm: PrayerAlarmScheduler.PlannedAlarm): Intent =
        Intent(context, PrayerAlarmReceiver::class.java).apply {
            action = PrayerAlarmScheduler.ACTION_PRAYER_ALARM
            putExtra(PrayerAlarmScheduler.EXTRA_PRAYER, alarm.prayer.key)
            putExtra(PrayerAlarmScheduler.EXTRA_TIME, alarm.atMillis)
            putExtra(PrayerAlarmScheduler.EXTRA_PRE, alarm.pre)
        }

    @Test
    fun theEarlyReminderIsPlannedForEveryPrayerOfTheDay() {
        val context = context()
        val now = earlyMorning()
        val planned = PrayerAlarmScheduler.planned(context, now)

        val reminders = planned.filter { it.pre }
        assertTrue("no early reminder was planned at all", reminders.isNotEmpty())
        assertEquals("one reminder per prayer of the day", 5, reminders.size)

        for (reminder in reminders) {
            val adhan = TimesRepository.day(now.toLocalDate()).at(reminder.prayer).toInstant().toEpochMilli()
            assertEquals(
                "the reminder for ${reminder.prayer.key} is not 15 minutes before the adhan",
                15L * 60L * 1000L,
                adhan - reminder.atMillis
            )
        }
    }

    @Test
    fun everyAlarmHasItsOwnRequestCode() {
        val context = context()
        val planned = PrayerAlarmScheduler.planned(context, earlyMorning())
        val codes = planned.map { it.requestCode }
        // A reminder used to land on the request code of a day-five alarm, so the later set
        // replaced it and the reminder never fired. No two alarms may share one now.
        assertEquals("two alarms share one request code: $codes", codes.size, codes.toSet().size)
    }

    @Test
    fun firingTheEarlyReminderPostsANotificationOnABannerChannel() {
        val context = context()
        NotificationHelper.ensureChannels(context)
        val reminder = PrayerAlarmScheduler.planned(context, earlyMorning()).first { it.pre }

        PrayerAlarmReceiver().onReceive(context, reminderIntent(context, reminder))

        val manager = context.getSystemService(NotificationManager::class.java)
        val posted = shadowOf(manager).allNotifications
        assertTrue("the early reminder posted no notification", posted.isNotEmpty())

        val notification = posted.last()
        // القناة بقت لكل صلاة على حدة (`prayer_pre_alert_v2_fajr` …) عشان كل صلاة تبقى
        // قناة مستقلة يقدر المستخدم يظبطها. الاختبار بيتحقق بالبادئة مش بالاسم الكامل.
        assertTrue(
            "the early reminder did not use a pre-alert channel: ${notification.channelId}",
            notification.channelId.startsWith(NotificationHelper.CHANNEL_PRE_ALERT)
        )

        val channel = manager.getNotificationChannel(notification.channelId)
        assertNotNull("the early reminder's channel does not exist", channel)
        assertEquals(
            "the early reminder must slide in as a banner, silently",
            NotificationManager.IMPORTANCE_HIGH,
            channel!!.importance
        )
    }

    @Test
    fun theEarlyReminderNamesTheAdhanTimeNotTheMinuteItFires() {
        val context = context()
        NotificationHelper.ensureChannels(context)
        val reminder = PrayerAlarmScheduler.planned(context, earlyMorning()).first { it.pre }
        val adhanAt = TimesRepository.day(java.time.LocalDate.now()).at(reminder.prayer)
        val adhanMillis = adhanAt.toInstant().toEpochMilli()

        PrayerAlarmReceiver().onReceive(context, reminderIntent(context, reminder).apply {
            putExtra(PrayerAlarmScheduler.EXTRA_ADHAN, adhanMillis)
        })

        val manager = context.getSystemService(NotificationManager::class.java)
        val text = shadowOf(manager).allNotifications.last()
            .extras.getCharSequence("android.text")?.toString().orEmpty()
        val adhanClock = com.gprayer.app.core.Formats.time(adhanAt, context)
        val reminderClock = com.gprayer.app.core.Formats.time(
            java.time.Instant.ofEpochMilli(reminder.atMillis).atZone(java.time.ZoneId.systemDefault()),
            context
        )
        // The reminder fires before the adhan; the body must name the adhan's own clock time.
        assertTrue("the body does not name the adhan time ($adhanClock): $text", text.contains(adhanClock))
        assertTrue("the body still names the minute it fires ($reminderClock): $text", !text.contains(reminderClock))
    }

    @Test
    fun aMissingNotificationPermissionStopsItQuietlyInsteadOfCrashing() {
        val context = context()
        NotificationHelper.ensureChannels(context)
        val reminder = PrayerAlarmScheduler.planned(context, earlyMorning()).first { it.pre }

        val manager = context.getSystemService(NotificationManager::class.java)
        shadowOf(manager).setNotificationsEnabled(false)
        PrayerAlarmReceiver().onReceive(context, reminderIntent(context, reminder))

        assertTrue("with notifications off nothing should be posted", shadowOf(manager).allNotifications.isEmpty())
    }
}
