package com.gprayer.app

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.gprayer.app.core.Prefs
import com.gprayer.app.notify.ReminderScheduler
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * SPEC: the daily ward is one reminder at the hour the reader picks, it has its own switch, and
 * it does not drag the other reminders with it.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [31])
class WardReminderTest {

    @Test
    fun theWardIsScheduledAtTheChosenHour() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        Prefs.init(context)
        Prefs.notificationsEnabled = true
        Prefs.adhkarRemindersOn = true
        Prefs.wardReminderOn = true
        Prefs.wardReminderHour = 21
        Prefs.wardReminderMinute = 30

        val ward = ReminderScheduler.upcoming(context).firstOrNull { it.first == ReminderScheduler.WARD }
        assertNotNull("the ward is not in the schedule", ward)
        val at = ward!!.second
        assertEquals("the ward is not at the hour the reader chose", 21, at.hour)
        assertEquals("the ward is not at the minute the reader chose", 30, at.minute)

        Prefs.wardReminderOn = false
        ReminderScheduler.reschedule(context)
        assertTrue("the adhkar reminders went off with the ward", Prefs.adhkarRemindersOn)
    }
}
