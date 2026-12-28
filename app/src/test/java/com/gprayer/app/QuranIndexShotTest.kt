package com.gprayer.app

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.view.View
import androidx.test.core.app.ApplicationProvider
import com.gprayer.app.core.Prefs
import com.gprayer.app.ui.QuranActivity
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File
import java.io.FileOutputStream

/**
 * SPEC: the Quran tab is one entry - the word, the log's door, the block that carries on where
 * the reader stopped, one search box, and three ways into the same list.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33], qualifiers = "ar-rEG-w411dp-h891dp-xxhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class QuranIndexShotTest {

    @Test
    fun theTabIsOneEntryWithThreeModes() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        Prefs.init(context)
        Prefs.continuePage = 42
        val activity = Robolectric.buildActivity(QuranActivity::class.java).setup().get()

        assertNotNull("no search box", activity.findViewById<View>(R.id.quranSearchBox))
        assertNotNull("no resume block", activity.findViewById<View>(R.id.resumeBlock))
        assertNotNull("no pages mode", activity.findViewById<View>(R.id.tabPages))

        val list = activity.findViewById<android.widget.ListView>(R.id.quranList)
        assertEquals("the list does not start on the surahs", 114, list.adapter.count)

        activity.findViewById<View>(R.id.tabPages).performClick()
        org.robolectric.Shadows.shadowOf(android.os.Looper.getMainLooper()).idle()
        assertEquals("the pages mode does not list 604 pages", 604, list.adapter.count)

        activity.findViewById<View>(R.id.tabJuz).performClick()
        org.robolectric.Shadows.shadowOf(android.os.Looper.getMainLooper()).idle()
        assertEquals("the juz mode does not list 30 juz", 30, list.adapter.count)

        activity.findViewById<View>(R.id.tabSurahs).performClick()
        org.robolectric.Shadows.shadowOf(android.os.Looper.getMainLooper()).idle()
        shot(activity.window.decorView, "quran-index-new")
    }

    private fun shot(root: View, name: String) {
        val bitmap = Bitmap.createBitmap(root.width, root.height, Bitmap.Config.ARGB_8888)
        root.draw(Canvas(bitmap))
        File("/tmp/shots").mkdirs()
        FileOutputStream("/tmp/shots/$name.png").use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
    }
}
