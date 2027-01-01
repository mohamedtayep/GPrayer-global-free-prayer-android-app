package com.gprayer.app

import android.content.Context
import android.view.View
import androidx.test.core.app.ApplicationProvider
import com.gprayer.app.core.Prefs
import com.gprayer.app.ui.QuranReaderActivity
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

/**
 * قرار محمد (٣٠ ديسمبر): القارئ النصي بيفتح **دائمًا على صفحة المطبوع**، و«التمرير المستمر»
 * و«القراءة الكبيرة» خيارين للمستخدم مش الافتراضي.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33], qualifiers = "ar-rEG-w411dp-h891dp-xxhdpi")
class ReadingModeDefaultTest {

    private fun context(): Context = ApplicationProvider.getApplicationContext()

    @Test
    fun aFreshInstallOpensOnThePrintedPage() {
        val context = context()
        Prefs.init(context)
        assertEquals("التمرير المستمر مش المفروض يكون شغال", false, Prefs.quranContinuous)
        assertEquals("القراءة الكبيرة مش المفروض تكون شغالة", false, Prefs.quranLargeReading)

        val activity = Robolectric.buildActivity(QuranReaderActivity::class.java).setup().get()
        shadowOf(android.os.Looper.getMainLooper()).idle()
        val pageList = activity.findViewById<View>(R.id.pageList)
        assertTrue("شريط التمرير المستمر ظاهر في الوضع الافتراضي", pageList == null || pageList.visibility == View.GONE)
    }
}
