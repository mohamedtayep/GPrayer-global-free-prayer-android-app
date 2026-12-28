package com.gprayer.app

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.view.View
import android.widget.ListView
import android.widget.TextView
import androidx.test.core.app.ApplicationProvider
import com.gprayer.app.core.Prefs
import com.gprayer.app.ui.ReadingLogActivity
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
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
 * SPEC: the reading log is one screen with three sections - where the reader stopped, the marks
 * he left, and the khatma he is carrying - in that order.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33], qualifiers = "ar-rEG-w411dp-h891dp-xxhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class ReadingLogSectionsTest {

    @Test
    fun theThreeSectionsAreThereAndTheFirstIsThePosition() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        Prefs.init(context)
        Prefs.continuePage = 120
        Prefs.continueSurah = 5
        Prefs.continueTime = System.currentTimeMillis()

        val activity = Robolectric.buildActivity(ReadingLogActivity::class.java).setup().get()
        val list = activity.findViewById<ListView>(R.id.logList)
        val position = activity.findViewById<TextView>(R.id.tabLog)
        val marks = activity.findViewById<TextView>(R.id.tabMarks)
        val khatma = activity.findViewById<TextView>(R.id.tabKhatma)
        assertNotNull("no position section", position)
        assertNotNull("no marks section", marks)
        assertNotNull("no khatma section", khatma)

        // The screen opens on the position, and it holds exactly the one place the reader left.
        assertEquals("the position section does not open first", 1, list.adapter.count)
        shot(activity.window.decorView, "log-position")

        marks.performClick()
        shadowOf(android.os.Looper.getMainLooper()).idle()
        assertEquals("the marks section is not the marks", 0, list.adapter.count)

        khatma.performClick()
        shadowOf(android.os.Looper.getMainLooper()).idle()
        assertEquals("the khatma section is not one row", 1, list.adapter.count)
        shot(activity.window.decorView, "log-khatma")
    }

    private fun shot(root: View, name: String) {
        val bitmap = Bitmap.createBitmap(root.width, root.height, Bitmap.Config.ARGB_8888)
        root.draw(Canvas(bitmap))
        File("/tmp/shots").mkdirs()
        FileOutputStream("/tmp/shots/$name.png").use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
    }
}
