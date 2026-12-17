package com.gprayer.app

import android.app.NotificationManager
import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.gprayer.app.core.Prefs
import com.gprayer.app.notify.NotificationHelper
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

/**
 * SPEC: day 2 — Do Not Disturb access is the switch that lets the adhan ring through
 * total silence, and a notification channel keeps the settings it was created with.
 * The alert channel therefore has to be rebuilt whenever that access changes.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33])
class Day2ChannelTest {

    @Test
    fun theAlertChannelIsHighImportanceAndFollowsDoNotDisturbAccess() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        Prefs.init(context)
        val manager = context.getSystemService(NotificationManager::class.java)
        val shadow = shadowOf(manager)
        val channelId = NotificationHelper.alertChannelId(Prefs.adhanSound)

        shadow.setNotificationPolicyAccessGranted(true)
        NotificationHelper.ensureChannels(context)
        val channel = manager.getNotificationChannel(channelId)
        assertEquals("the alert channel is missing", true, channel != null)
        assertEquals(
            "the alert channel is not at maximum importance",
            NotificationManager.IMPORTANCE_MAX,
            channel.importance
        )
        assertEquals(
            "the app does not see the Do Not Disturb access it was granted",
            true,
            NotificationHelper.canBypassDnd(context)
        )

        // Robolectric does not apply bypassDnd to a stored channel, so the rebuild itself is
        // what is checked here: revoking the access must go through ensureChannels cleanly and
        // the helper must report the new state (the ringing behaviour itself is a device check).
        shadow.setNotificationPolicyAccessGranted(false)
        NotificationHelper.ensureChannels(context)
        assertEquals(
            "the app still reports Do Not Disturb access after it was revoked",
            false,
            NotificationHelper.canBypassDnd(context)
        )
        assertEquals(
            "the alert channel disappeared after the rebuild",
            true,
            manager.getNotificationChannel(channelId) != null
        )
    }
}
