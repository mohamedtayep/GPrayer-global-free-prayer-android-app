package com.gprayer.app

import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Canvas
import android.os.Looper
import android.view.View
import androidx.test.core.app.ApplicationProvider
import com.gprayer.app.core.Prefs
import com.gprayer.app.ui.SettingsActivity
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File
import java.io.FileOutputStream

/** كل أقسام الضبط، ثيم ليلي، 360×780dp = 1080×2340px. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33], qualifiers = "ar-rEG-w360dp-h780dp-xxhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class SettingsSectionsShotTest {

    private val out = File("/tmp/shots").apply { mkdirs() }
    private val context: Context get() = ApplicationProvider.getApplicationContext()

    private fun shoot(activity: android.app.Activity, name: String) {
        val root = activity.window.decorView
        root.measure(
            View.MeasureSpec.makeMeasureSpec(1080, View.MeasureSpec.EXACTLY),
            View.MeasureSpec.makeMeasureSpec(2340, View.MeasureSpec.EXACTLY)
        )
        root.layout(0, 0, 1080, 2340)
        shadowOf(Looper.getMainLooper()).idle()
        val bmp = Bitmap.createBitmap(1080, 2340, Bitmap.Config.ARGB_8888)
        root.draw(Canvas(bmp))
        FileOutputStream(File(out, "$name.png")).use { bmp.compress(Bitmap.CompressFormat.PNG, 100, it) }
        println("SHOT $name")
    }

    @Test
    fun notificationsDay() {
        Prefs.init(context)
        Prefs.onboarded = true
        Prefs.nightTheme = false
        val intent = Intent(context, SettingsActivity::class.java).putExtra("settings_section", 2)
        val a = Robolectric.buildActivity(SettingsActivity::class.java, intent).setup().get()
        shadowOf(Looper.getMainLooper()).idle()
        shoot(a, "48-sec-notifications-day")
    }

    @Test
    fun sections() {
        Prefs.init(context)
        Prefs.onboarded = true
        Prefs.nightTheme = true
        val parts = listOf(
            1 to "41-sec-prayer",
            2 to "42-sec-adhan",
            7 to "43-sec-reminders",
            4 to "44-sec-quran",
            3 to "45-sec-look",
            5 to "46-sec-data",
            6 to "47-sec-about"
        )
        for ((part, name) in parts) {
            val intent = Intent(context, SettingsActivity::class.java)
                .putExtra("settings_section", part)
            val a = Robolectric.buildActivity(SettingsActivity::class.java, intent).setup().get()
            shadowOf(Looper.getMainLooper()).idle()
            shoot(a, name)
        }
    }
}
