package com.gprayer.app

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.os.Looper
import android.view.View
import androidx.test.core.app.ApplicationProvider
import com.gprayer.app.core.Prefs
import com.gprayer.app.ui.QuranReaderActivity
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File
import java.io.FileOutputStream

/**
 * SPEC: design v19 screens 32–37 — the one tools sheet, every tab. Each tab is rendered to its
 * own PNG so the design can be compared screen by screen, and the tab must actually carry the
 * body of that tab (an empty sheet is a failure, not a screenshot).
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33], qualifiers = "ar-rEG-w411dp-h891dp-xxhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class SheetTabsTest {

    private val names = listOf("settings", "tajweed", "listen", "hifz", "khatma", "marks")

    @Test
    fun everyTabDrawsItsOwnBody() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        Prefs.init(context)
        val controller = Robolectric.buildActivity(QuranReaderActivity::class.java).setup()
        shadowOf(Looper.getMainLooper()).idle()
        val reader = controller.get()
        val outDir = File("/tmp/sheet-tabs").apply { mkdirs() }

        for ((index, name) in names.withIndex()) {
            reader.openSheet(index)
            shadowOf(Looper.getMainLooper()).idle()
            val root: View = reader.window.decorView
            root.measure(
                View.MeasureSpec.makeMeasureSpec(1080, View.MeasureSpec.EXACTLY),
                View.MeasureSpec.makeMeasureSpec(1900, View.MeasureSpec.EXACTLY)
            )
            root.layout(0, 0, 1080, 1900)
            shadowOf(Looper.getMainLooper()).idle()

            val body = root.findViewById<android.view.ViewGroup>(R.id.sheetBody)
            assertTrue("$name: the sheet body is empty", body != null && body.childCount > 0)
            assertTrue("$name: the sheet body has no height", body.height > 40)

            val bitmap = Bitmap.createBitmap(1080, 1900, Bitmap.Config.ARGB_8888)
            root.draw(Canvas(bitmap))
            FileOutputStream("${outDir.path}/sheet-$name.png").use {
                bitmap.compress(Bitmap.CompressFormat.PNG, 100, it)
            }
        }
    }
}
