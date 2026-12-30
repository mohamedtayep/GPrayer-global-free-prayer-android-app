package com.gprayer.app

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.os.Looper
import androidx.test.core.app.ApplicationProvider
import com.gprayer.app.core.LocaleHelper
import com.gprayer.app.core.Prefs
import com.gprayer.app.ui.MainActivity
import com.gprayer.app.ui.SettingsActivity
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.FileOutputStream

/**
 * SPEC: the twenty-two interfaces are real. The switch itself is asserted, and the screen is
 * rendered in a language that is neither Arabic nor English so it can be looked at.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33], qualifiers = "ar-rEG-w411dp-h891dp-xxhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class LanguageShotTest {

    private fun shoot(name: String, activity: Class<out android.app.Activity>) {
        val controller = Robolectric.buildActivity(activity).setup()
        shadowOf(Looper.getMainLooper()).idle()
        val root = controller.get().window.decorView
        root.measure(
            android.view.View.MeasureSpec.makeMeasureSpec(1080, android.view.View.MeasureSpec.EXACTLY),
            android.view.View.MeasureSpec.makeMeasureSpec(1900, android.view.View.MeasureSpec.EXACTLY)
        )
        root.layout(0, 0, 1080, 1900)
        val bitmap = Bitmap.createBitmap(1080, 1900, Bitmap.Config.ARGB_8888)
        root.draw(Canvas(bitmap))
        FileOutputStream("/tmp/shot-$name.png").use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
    }

    @Test
    fun pickingGermanResolvesGermanStrings() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        Prefs.init(context)
        Prefs.language = "de"
        assertEquals("de", LocaleHelper.tag())
        val wrapped = LocaleHelper.wrap(context)
        assertEquals("Gebet", wrapped.getString(R.string.nav_prayer))
        assertEquals("Koran", wrapped.getString(R.string.nav_quran))
        Prefs.language = "zh"
        assertEquals("zh", LocaleHelper.tag())
        val chinese = LocaleHelper.wrap(context)
        val chineseQuran = chinese.getString(R.string.nav_quran)
        org.junit.Assert.assertNotEquals("Koran", chineseQuran)
        org.junit.Assert.assertTrue("the Chinese interface is blank", chineseQuran.isNotBlank())
    }

    @Test
    @Config(sdk = [33], qualifiers = "de-rDE-w411dp-h891dp-xxhdpi")
    fun theScreenInGerman() {
        shoot("de-main", MainActivity::class.java)
        shoot("de-settings", SettingsActivity::class.java)
    }

    @Test
    @Config(sdk = [33], qualifiers = "zh-rCN-w411dp-h891dp-xxhdpi")
    fun theScreenInChinese() {
        shoot("zh-main", MainActivity::class.java)
    }
}
