package com.gprayer.app

import android.app.Activity
import android.app.NotificationManager
import android.content.Context
import android.os.Looper
import android.view.View
import androidx.test.core.app.ApplicationProvider
import com.gprayer.app.core.Prefs
import com.gprayer.app.core.Readiness
import com.gprayer.app.notify.PrayerAlarmScheduler
import com.gprayer.app.ui.AdhanReadinessActivity
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.FileOutputStream

/**
 * SPEC: day 2 — the readiness screen and its exportable log.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33])
class Day2ReadinessTest {

    @Test
    fun theFourChecksFollowTheSystemState() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        Prefs.init(context)
        val manager = context.getSystemService(NotificationManager::class.java)
        val shadow = shadowOf(manager)
        shadow.setNotificationsEnabled(true)
        val okItems = Readiness.items(context)
        assertTrue("readiness must always report the four checks", okItems.size == 4)
        assertTrue(
            "notifications were reported missing while enabled",
            okItems.first { it.check == Readiness.Check.NOTIFICATIONS }.ok
        )

        shadow.setNotificationsEnabled(false)
        val after = Readiness.items(context)
        assertTrue(
            "notifications were reported allowed after being disabled",
            !after.first { it.check == Readiness.Check.NOTIFICATIONS }.ok
        )
    }

    @Test
    fun theExportedLogCarriesTheChecksAndTheVersion() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        Prefs.init(context)
        PrayerAlarmScheduler.reschedule(context)
        val file = Readiness.exportLog(context)
        assertTrue("the log file was not written", file.exists() && file.length() > 0)
        val body = file.readText()
        assertTrue("the log has no version line", body.contains("version:"))
        assertTrue("the log has no exact-alarm line", body.contains("exact_alarms:"))
        assertTrue("the log has no scheduled count", body.contains("alarms_scheduled:"))
        assertTrue("the log has no on-device entries", body.contains("on-device log"))
    }

    @Test
    @GraphicsMode(GraphicsMode.Mode.NATIVE)
    @Config(sdk = [33], qualifiers = "ar-rEG-w411dp-h891dp-xxhdpi")
    fun theScreenDraws() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        Prefs.init(context)
        val controller = Robolectric.buildActivity(AdhanReadinessActivity::class.java).setup()
        shadowOf(Looper.getMainLooper()).idle()
        val activity: Activity = controller.get()
        val root: View = activity.window.decorView
        assertNotNull("the readiness screen has no content", root)
        root.measure(
            View.MeasureSpec.makeMeasureSpec(1080, View.MeasureSpec.EXACTLY),
            View.MeasureSpec.makeMeasureSpec(1900, View.MeasureSpec.EXACTLY)
        )
        root.layout(0, 0, 1080, 1900)
        val bitmap = android.graphics.Bitmap.createBitmap(1080, 1900, android.graphics.Bitmap.Config.ARGB_8888)
        root.draw(android.graphics.Canvas(bitmap))
        FileOutputStream("/tmp/shot-readiness.png").use { bitmap.compress(android.graphics.Bitmap.CompressFormat.PNG, 100, it) }
    }
}
