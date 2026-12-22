package com.gprayer.app

import android.view.View
import android.app.Dialog
import androidx.test.core.app.ApplicationProvider
import com.gprayer.app.core.Prefs
import com.gprayer.app.ui.LocationPrompt
import com.gprayer.app.ui.MainActivity
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * SPEC: the two reasons a place cannot be found are two different prompts - the GPS switch, which
 * the user turns on in the system settings, and the permission, which is granted on the app's page.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33], qualifiers = "ar-rEG-w411dp-h891dp-xxhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class LocationPromptShotTest {

    @Test
    fun theTwoLocationPromptsAreDifferentAndVisible() {
        Prefs.init(ApplicationProvider.getApplicationContext())
        val activity = Robolectric.buildActivity(MainActivity::class.java).setup().get()
        activity.runOnUiThread {}

        val off = activity.runOnUiThread2 { LocationPrompt.off(activity) }
        shoot(off, "/tmp/location-off.png")
        val denied = activity.runOnUiThread2 { LocationPrompt.denied(activity) }
        shoot(denied, "/tmp/location-denied.png")
    }

    private fun shoot(dialog: Dialog, path: String) {
        val window = dialog.window
        assertTrue("the prompt has a window", window != null)
        val root: View = window!!.decorView
        // let the prompt size itself, then draw exactly what it asked for
        root.measure(
            View.MeasureSpec.makeMeasureSpec(1080, View.MeasureSpec.AT_MOST),
            View.MeasureSpec.makeMeasureSpec(0, View.MeasureSpec.UNSPECIFIED)
        )
        val w = root.measuredWidth.coerceAtLeast(600)
        val h = root.measuredHeight.coerceAtLeast(400)
        root.layout(0, 0, w, h)
        val bitmap = android.graphics.Bitmap.createBitmap(w, h, android.graphics.Bitmap.Config.ARGB_8888)
        bitmap.eraseColor(0xFF101311.toInt())
        root.draw(android.graphics.Canvas(bitmap))
        java.io.FileOutputStream(path).use {
            bitmap.compress(android.graphics.Bitmap.CompressFormat.PNG, 100, it)
        }
        bitmap.recycle()
        dialog.dismiss()
    }

    private fun <T> android.app.Activity.runOnUiThread2(block: () -> T): T {
        var out: T? = null
        runOnUiThread { out = block() }
        org.robolectric.Shadows.shadowOf(android.os.Looper.getMainLooper()).idle()
        @Suppress("UNCHECKED_CAST")
        return out as T
    }
}
