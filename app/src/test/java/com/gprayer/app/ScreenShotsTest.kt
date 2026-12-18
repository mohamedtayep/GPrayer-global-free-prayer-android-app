package com.gprayer.app

import android.app.Activity
import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.os.Looper
import android.view.View
import androidx.test.core.app.ApplicationProvider
import com.gprayer.app.core.Prefs
import com.gprayer.app.ui.LibraryActivity
import com.gprayer.app.ui.MainActivity
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.FileOutputStream

/** Renders the main screens to PNG so the layout can be looked at, not just compiled. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33], qualifiers = "ar-rEG-w411dp-h891dp-xxhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class ScreenShotsTest {

    private fun shoot(activity: Class<out Activity>, name: String) {
        val context = ApplicationProvider.getApplicationContext<Context>()
        Prefs.init(context)
        val controller = Robolectric.buildActivity(activity).setup()
        shadowOf(Looper.getMainLooper()).idle()
        val root: View = controller.get().window.decorView
        root.measure(
            View.MeasureSpec.makeMeasureSpec(1080, View.MeasureSpec.EXACTLY),
            View.MeasureSpec.makeMeasureSpec(1900, View.MeasureSpec.EXACTLY)
        )
        root.layout(0, 0, 1080, 1900)
        val bitmap = Bitmap.createBitmap(1080, 1900, Bitmap.Config.ARGB_8888)
        root.draw(Canvas(bitmap))
        FileOutputStream("/tmp/shot-$name.png").use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
    }

    @Test
    fun mainScreen() = shoot(MainActivity::class.java, "main")

    @Test
    fun libraryScreen() = shoot(LibraryActivity::class.java, "library")


    @Test
    fun readerScreen() = shoot(com.gprayer.app.ui.QuranReaderActivity::class.java, "reader")

    /** The same reader with its action bar showing: the home button lives there. */
    @Test
    fun readerWithChrome() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        Prefs.init(context)
        val controller = Robolectric.buildActivity(com.gprayer.app.ui.QuranReaderActivity::class.java).setup()
        shadowOf(Looper.getMainLooper()).idle()
        val activity = controller.get() as com.gprayer.app.ui.QuranReaderActivity
        activity.setChrome(true)
        shadowOf(Looper.getMainLooper()).idle()
        val root: View = activity.window.decorView
        root.measure(
            View.MeasureSpec.makeMeasureSpec(1080, View.MeasureSpec.EXACTLY),
            View.MeasureSpec.makeMeasureSpec(1900, View.MeasureSpec.EXACTLY)
        )
        root.layout(0, 0, 1080, 1900)
        val bitmap = Bitmap.createBitmap(1080, 1900, Bitmap.Config.ARGB_8888)
        root.draw(Canvas(bitmap))
        FileOutputStream("/tmp/shot-reader-chrome.png").use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
    }

    @Test
    fun settingsScreen() = shoot(com.gprayer.app.ui.SettingsActivity::class.java, "settings")

    @Test
    fun onboardingScreen() = shoot(com.gprayer.app.ui.OnboardingActivity::class.java, "onboarding")

    /** The first-run fallback: the picker as it opens, before anything is typed. */
    @Test
    fun cityPickerEmpty() = shootPicker("", "citypicker")

    /** The same screen with a city typed, showing «المنصورة · الدقهلية». */
    @Test
    fun cityPickerTyped() = shootPicker("المنصورة", "citypicker-typed")

    private fun shootPicker(query: String, name: String) {
        val context = ApplicationProvider.getApplicationContext<Context>()
        Prefs.init(context)
        val controller = Robolectric.buildActivity(com.gprayer.app.ui.CityPickerActivity::class.java).setup()
        shadowOf(Looper.getMainLooper()).idle()
        val root: View = controller.get().window.decorView
        if (query.isNotEmpty()) {
            val input = findEditText(root)
            requireNotNull(input) { "no search field on the picker" }
            input.setText(query)
            shadowOf(Looper.getMainLooper()).idle()
        }
        root.measure(
            View.MeasureSpec.makeMeasureSpec(1080, View.MeasureSpec.EXACTLY),
            View.MeasureSpec.makeMeasureSpec(1900, View.MeasureSpec.EXACTLY)
        )
        root.layout(0, 0, 1080, 1900)
        val bitmap = Bitmap.createBitmap(1080, 1900, Bitmap.Config.ARGB_8888)
        root.draw(Canvas(bitmap))
        FileOutputStream("/tmp/shot-$name.png").use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
    }

    private fun findEditText(view: View): android.widget.EditText? {
        if (view is android.widget.EditText) return view
        if (view is android.view.ViewGroup) {
            for (i in 0 until view.childCount) findEditText(view.getChildAt(i))?.let { return it }
        }
        return null
    }

}
