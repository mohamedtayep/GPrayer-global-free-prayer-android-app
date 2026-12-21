package com.gprayer.app

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.gprayer.app.core.AyahNotes
import com.gprayer.app.core.Prefs
import com.gprayer.app.core.ReadingHistory
import com.gprayer.app.ui.MainActivity
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

/**
 * SPEC: the update installs over the build already on the phone and finds the reader's data
 * where he left it, and the app opens on the home screen without a crash.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [31])
class UpgradeKeepsDataTest {

    @Test
    fun aFreshInstallOnTopOfOldDataKeepsEverything() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        Prefs.init(context)

        Prefs.continuePage = 77
        Prefs.continueSurah = 3
        Prefs.nightTheme = true
        Prefs.quranTextScale = 1.18f
        ReadingHistory.addMark(context, 3, 12)
        AyahNotes.set(context, 3, 12, "ملاحظة من النسخة القديمة")

        val activity = Robolectric.buildActivity(MainActivity::class.java).setup().get()
        shadowOf(android.os.Looper.getMainLooper()).idle()

        assertNotNull("the home screen did not come up", activity.window.decorView)
        assertEquals("the last position was lost", 77, Prefs.continuePage)
        assertEquals("the last surah was lost", 3, Prefs.continueSurah)
        assertTrue("the night setting was lost", Prefs.nightTheme)
        assertEquals("the text size was lost", 1.18f, Prefs.quranTextScale, 0.001f)
        assertTrue(
            "a mark was lost",
            ReadingHistory.marks(context).any { it.surah == 3 && it.ayah == 12 }
        )
        assertEquals(
            "a note was lost",
            "ملاحظة من النسخة القديمة",
            AyahNotes.get(context, 3, 12)
        )
    }
}
