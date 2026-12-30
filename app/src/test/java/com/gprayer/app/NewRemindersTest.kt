package com.gprayer.app

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.os.Looper
import android.view.View
import androidx.test.core.app.ApplicationProvider
import com.gprayer.app.core.AppTheme
import com.gprayer.app.core.Prefs
import com.gprayer.app.notify.ReminderScheduler
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.FileOutputStream

/** «صليت؟» والأيام البيض بقوا في الجدول، وبيجوا في المستقبل. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33], qualifiers = "ar-rEG-w360dp-h720dp-hdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class NewRemindersTest {

    private fun shot(view: View, name: String) {
        val b = Bitmap.createBitmap(360, 720, Bitmap.Config.ARGB_8888)
        val c = Canvas(b)
        c.scale(360f / view.width, 720f / view.height)
        view.draw(c)
        FileOutputStream(TestShots.path("$name.png")).use { b.compress(Bitmap.CompressFormat.PNG, 100, it) }
        b.recycle()
    }

    @Test
    fun theNewRemindersAreOnTheCalendar() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        Prefs.init(context); Prefs.language = "ar"; Prefs.theme = AppTheme.WHITE
        Prefs.prayedReminderOn = true
        Prefs.whiteDaysReminderOn = true
        val all = ReminderScheduler.upcoming(context)
        val kinds = all.map { it.first }
        println("PROBE reminders=" + kinds)
        for (i in 0..4) assertTrue("prayed reminder ${i} is scheduled", kinds.contains(ReminderScheduler.PRAYED_BASE + i))
        assertTrue("white eve is scheduled", kinds.contains(ReminderScheduler.WHITE_EVE))
        assertTrue("white day is scheduled", kinds.contains(ReminderScheduler.WHITE_DAY))
        val now = java.time.ZonedDateTime.now(Prefs.zone())
        all.forEach { println("PROBE kind=" + it.first + " at " + it.second) }
        assertTrue("all of them are in the future", all.all { it.second.isAfter(now) })
    }

    @Test
    fun theSettingsShowTheNewSwitches() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        Prefs.init(context); Prefs.language = "ar"; Prefs.theme = AppTheme.WHITE
        val a = Robolectric.buildActivity(com.gprayer.app.ui.SettingsActivity::class.java).setup().get()
        shadowOf(Looper.getMainLooper()).idle()
        val root = a.window.decorView
        root.measure(
            View.MeasureSpec.makeMeasureSpec(540, View.MeasureSpec.EXACTLY),
            View.MeasureSpec.makeMeasureSpec(1080, View.MeasureSpec.EXACTLY)
        )
        root.layout(0, 0, 540, 1080)
        shadowOf(Looper.getMainLooper()).idle()
        shot(root, "settings-notif")
        println("PROBE settings rendered")
    }
}
