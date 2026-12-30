package com.gprayer.app

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.os.Looper
import android.view.View
import androidx.test.core.app.ApplicationProvider
import com.gprayer.app.core.Prefs
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File
import java.io.FileOutputStream

/** The two screens changed in this batch, rendered at phone size. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [31], qualifiers = "ar-rEG-w411dp-h891dp-xxhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class LookShotTest {

    private fun shoot(activity: android.app.Activity, name: String) {
        shadowOf(Looper.getMainLooper()).idle()
        val root = activity.window.decorView
        root.measure(
            View.MeasureSpec.makeMeasureSpec(810, View.MeasureSpec.EXACTLY),
            View.MeasureSpec.makeMeasureSpec(1650, View.MeasureSpec.EXACTLY)
        )
        root.layout(0, 0, 810, 1650)
        val bitmap = Bitmap.createBitmap(810, 1650, Bitmap.Config.ARGB_8888)
        root.draw(Canvas(bitmap))
        File("/tmp/shots").mkdirs()
        FileOutputStream(File("/tmp/shots/$name.png")).use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
    }

    @Test
    fun timesAndTasbih() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        Prefs.init(context)
        Prefs.onboarded = true

        val times = Robolectric.buildActivity(com.gprayer.app.ui.MainActivity::class.java).setup()
        shadowOf(Looper.getMainLooper()).idle()
        shoot(times.get(), "21-times-labels")
        times.get().finish()

        // A chapter chosen, so the card shows the dhikr of the moment and its position.
        Prefs.tasbihChapter = com.gprayer.app.core.AdhkarRepository.MORNING_EVENING
        Prefs.tasbihIndex = 0
        Prefs.tasbihCount = 3
        val tasbih = Robolectric.buildActivity(com.gprayer.app.ui.TasbihActivity::class.java).setup()
        shadowOf(Looper.getMainLooper()).idle()
        shoot(tasbih.get(), "21-tasbih-card")
        tasbih.get().finish()
    }
}
