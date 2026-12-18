package com.gprayer.app

import android.app.NotificationManager
import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.gprayer.app.core.Prefs
import com.gprayer.app.notify.NotificationHelper
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * SPEC: every reminder meant to be seen must show a banner. A LOW channel shows neither a
 * banner nor a badge, and Android will not raise a channel after it is created — so each
 * visible kind gets a channel created at DEFAULT from the start.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33])
class ChannelImportanceTest {

    private fun channels(): NotificationManager {
        val context = ApplicationProvider.getApplicationContext<Context>()
        Prefs.init(context)
        NotificationHelper.ensureChannels(context)
        return context.getSystemService(NotificationManager::class.java)
    }

    @Test
    fun everyVisibleChannelIsAtLeastDefault() {
        val manager = channels()
        for (id in listOf(NotificationHelper.CHANNEL_PRE_ALERT, NotificationHelper.CHANNEL_REMINDER, NotificationHelper.CHANNEL_VIBRATE)) {
            val channel = manager.getNotificationChannel(id)
            assertNotNull("channel $id is missing", channel)
            assertEquals("channel $id would not show a banner", NotificationManager.IMPORTANCE_DEFAULT, channel!!.importance)
        }
    }

    @Test
    fun theAdhanChannelStaysAtMaximumAndTheReminderIsSilent() {
        val manager = channels()
        val adhan = manager.getNotificationChannel(NotificationHelper.alertChannelId(Prefs.adhanSound))
        assertNotNull("the adhan channel is missing", adhan)
        assertEquals(NotificationManager.IMPORTANCE_MAX, adhan!!.importance)

        val reminder = manager.getNotificationChannel(NotificationHelper.CHANNEL_REMINDER)!!
        assertEquals("the reminder must not make a sound", null, reminder.sound)
    }
}
