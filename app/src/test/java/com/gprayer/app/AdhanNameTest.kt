package com.gprayer.app

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.os.Looper
import android.view.View
import android.view.ViewGroup
import android.widget.TextView
import androidx.test.core.app.ApplicationProvider
import com.gprayer.app.core.AdhanSound
import com.gprayer.app.core.Prefs
import com.gprayer.app.ui.SettingsActivity
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.FileOutputStream

/** After picking a file, settings has to show that file's name. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33], qualifiers = "ar-rEG-w411dp-h891dp-xxhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class AdhanNameTest {

    private fun texts(view: View): List<String> {
        val out = ArrayList<String>()
        if (view is TextView) out.add(view.text?.toString().orEmpty())
        if (view is ViewGroup) for (i in 0 until view.childCount) out.addAll(texts(view.getChildAt(i)))
        return out
    }

    @Test
    fun settingsShowsThePickedAdhanFileName() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        Prefs.init(context)
        Prefs.adhanSound = AdhanSound.DeviceFile("content://com.android.providers.media.documents/document/audio%3A42")
        Prefs.adhanDeviceName = "adhan_makkah.mp3"

        val controller = Robolectric.buildActivity(SettingsActivity::class.java).setup()
        shadowOf(Looper.getMainLooper()).idle()
        val activity = controller.get()
        val root: View = activity.window.decorView
        root.measure(
            View.MeasureSpec.makeMeasureSpec(1080, View.MeasureSpec.EXACTLY),
            View.MeasureSpec.makeMeasureSpec(1900, View.MeasureSpec.EXACTLY)
        )
        root.layout(0, 0, 1080, 1900)

        // SPEC: the user's decision (20 Dec) - a file name is an identifier, not a number:
        // it reads exactly as it does on the phone, never through the interface's digit converter.
        val shown = texts(root)
        assertTrue(
            "the file name is not on the screen: " + shown.filter { it.contains("أذان", ignoreCase = true) },
            shown.any { it.contains("adhan_makkah.mp3") }
        )
        val converted = com.gprayer.app.core.Digits.of("adhan_makkah.mp3")
        assertTrue(
            "the file name was digit-converted on the screen: $shown",
            shown.none { it.contains(converted) }
        )
        assertTrue("no current-adhan line", shown.any { it.contains("الأذان الحالي") })

        val bitmap = Bitmap.createBitmap(1080, 1900, Bitmap.Config.ARGB_8888)
        root.draw(Canvas(bitmap))
        FileOutputStream("/tmp/shot-settings-adhan.png").use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
    }
}
