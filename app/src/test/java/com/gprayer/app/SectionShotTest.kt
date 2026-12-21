package com.gprayer.app

import android.view.View
import androidx.test.core.app.ApplicationProvider
import com.gprayer.app.core.Prefs
import com.gprayer.app.ui.QuranReaderActivity
import com.gprayer.app.ui.ReaderSheet
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** SPEC: each panel cell opens its own section, and that section shows as the app draws it. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33], qualifiers = "ar-rEG-w411dp-h891dp-xxhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class SectionShotTest {

    @Test
    fun hifzAndKhatmaSectionsOpenOnTheirOwn() {
        Prefs.init(ApplicationProvider.getApplicationContext())
        val activity = Robolectric.buildActivity(QuranReaderActivity::class.java).setup().get()
        val root = activity.window.decorView
        val w = root.width.coerceAtLeast(1080)
        val h = root.height.coerceAtLeast(1900)
        val ex = View.MeasureSpec.makeMeasureSpec(w, View.MeasureSpec.EXACTLY)
        val ey = View.MeasureSpec.makeMeasureSpec(h, View.MeasureSpec.EXACTLY)

        for ((tab, name) in listOf(
            ReaderSheet.TAB_HIFZ to "hifz",
            ReaderSheet.TAB_KHATMA to "khatma",
            ReaderSheet.TAB_SETTINGS to "settings",
            ReaderSheet.TAB_TAJWEED to "tajweed",
            ReaderSheet.TAB_MARKS to "marks"
        )) {
            activity.openSheet(tab)
            activity.runOnUiThread {}
            assertTrue("the sheet is open", activity.isSheetOpenForTest())
            activity.runOnUiThread {
                root.measure(ex, ey)
                root.layout(0, 0, w, h)
                activity.sheetViewForTest()?.translationY = 0f
            }
            val bitmap = android.graphics.Bitmap.createBitmap(w, h, android.graphics.Bitmap.Config.ARGB_8888)
            root.draw(android.graphics.Canvas(bitmap))
            java.io.FileOutputStream("/tmp/section-$name.png").use {
                bitmap.compress(android.graphics.Bitmap.CompressFormat.PNG, 100, it)
            }
            bitmap.recycle()
            activity.closeSheet()
            activity.runOnUiThread {}
        }
    }
}
