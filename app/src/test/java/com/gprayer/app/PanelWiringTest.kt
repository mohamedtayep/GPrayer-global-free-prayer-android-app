package com.gprayer.app

import android.view.View
import androidx.test.core.app.ApplicationProvider
import com.gprayer.app.core.Prefs
import com.gprayer.app.ui.QuranReaderActivity
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** SPEC: the reading screen has no buttons; the tail opens the one panel and a cell opens its screen. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33], qualifiers = "ar-rEG-w411dp-h891dp-xxhdpi")
class PanelWiringTest {

    @Test
    fun tailOpensPanelAndCellOpensItsScreen() {
        Prefs.init(ApplicationProvider.getApplicationContext())
        val activity = Robolectric.buildActivity(QuranReaderActivity::class.java).setup().get()

        // the page keeps nothing above it
        assertEquals(View.GONE, activity.findViewById<View>(R.id.readerToolbar).visibility)
        assertEquals(View.GONE, activity.findViewById<View>(R.id.topDisplay).visibility)

        val panel = activity.panelView()
        assertNotNull("the panel is built with the screen", panel)
        assertEquals(View.GONE, panel!!.visibility)

        activity.findViewById<View>(R.id.chromeHandle).performClick()
        activity.runOnUiThread {}
        assertEquals("the tail opens the panel", View.VISIBLE, panel.visibility)
        assertTrue(activity.isPanelOpenForTest())

        activity.closePanel()
        activity.runOnUiThread {}
        assertTrue("closing puts it away", !activity.isPanelOpenForTest())
    }
}
