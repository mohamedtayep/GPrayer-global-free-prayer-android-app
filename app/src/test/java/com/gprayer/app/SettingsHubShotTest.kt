package com.gprayer.app

import android.app.Activity
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Canvas
import android.os.Looper
import android.view.View
import androidx.test.core.app.ApplicationProvider
import com.gprayer.app.core.AppTheme
import com.gprayer.app.core.CalcMethod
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

/** The settings as six doors, and one door open. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33], qualifiers = "ar-rEG-w411dp-h891dp-xxhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class SettingsHubShotTest {

    private val width = 1080
    private val height = 2400

    private fun prepare(theme: AppTheme): Context {
        val context = ApplicationProvider.getApplicationContext<Context>()
        Prefs.init(context)
        Prefs.city = "القاهرة"
        Prefs.cityManual = true
        Prefs.hasLocation = false
        Prefs.lat = 30.0444
        Prefs.lon = 31.2357
        Prefs.method = CalcMethod.EGYPTIAN
        Prefs.methodPickedByHand = true
        Prefs.theme = theme
        Prefs.language = "ar"
        return context
    }

    private fun shoot(part: Int, name: String) {
        val context = prepare(AppTheme.WHITE)
        val intent = Intent(context, SettingsActivity::class.java).putExtra("settings_section", part)
        val activity: Activity = Robolectric.buildActivity(SettingsActivity::class.java, intent).setup().get()
        shadowOf(Looper.getMainLooper()).idle()
        val root: View = activity.window.decorView
        root.measure(
            View.MeasureSpec.makeMeasureSpec(width, View.MeasureSpec.EXACTLY),
            View.MeasureSpec.makeMeasureSpec(height, View.MeasureSpec.EXACTLY)
        )
        root.layout(0, 0, width, height)
        val bitmap = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
        root.draw(Canvas(bitmap))
        File("/tmp/settings").mkdirs()
        FileOutputStream("/tmp/settings/$name.png").use {
            bitmap.compress(Bitmap.CompressFormat.PNG, 100, it)
        }
    }

    @Test
    fun theListOfSix() {
        shoot(0, "settings-hub")
    }

    @Test
    fun theNotificationsPart() {
        shoot(2, "settings-notif")
    }
}
