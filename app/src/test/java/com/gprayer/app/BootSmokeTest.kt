package com.gprayer.app

import android.app.Activity
import android.os.Looper
import com.gprayer.app.ui.LibraryActivity
import com.gprayer.app.ui.MainActivity
import com.gprayer.app.ui.MushafDownloadActivity
import com.gprayer.app.ui.QuranActivity
import com.gprayer.app.ui.SettingsActivity
import org.junit.Assert.assertNotNull
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

/**
 * Every main screen has to come up without throwing. This is the check that catches a
 * launch crash before it reaches a phone.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33])
class BootSmokeTest {

    private fun boot(activity: Class<out Activity>): Activity {
        val controller = Robolectric.buildActivity(activity).setup()
        shadowOf(Looper.getMainLooper()).idle()
        val instance = controller.get()
        assertNotNull("${activity.simpleName} did not start", instance)
        assertNotNull("${activity.simpleName} has no content", instance.window.decorView)
        return instance
    }

    @Test
    fun mainScreenStarts() {
        boot(MainActivity::class.java)
    }

    @Test
    fun quranScreenStarts() {
        boot(QuranActivity::class.java)
    }

    @Test
    fun libraryScreenStarts() {
        boot(LibraryActivity::class.java)
    }

    @Test
    fun settingsScreenStarts() {
        boot(SettingsActivity::class.java)
    }

    @Test
    fun bookmarksScreenStarts() {
        boot(com.gprayer.app.ui.BookmarksActivity::class.java)
    }


    @Test
    fun downloadScreenStarts() {
        boot(MushafDownloadActivity::class.java)
    }
}
