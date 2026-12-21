package com.gprayer.app

import android.content.Context
import android.os.Looper
import android.view.View
import android.view.ViewGroup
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
import org.robolectric.shadows.ShadowLooper
import java.util.concurrent.TimeUnit

/** SPEC: the automatic scroll moves the sheet the reader is actually looking at - here, the large
 *  reading mode - instead of turning pages behind a hidden pager. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33], qualifiers = "ar-rEG-w411dp-h891dp-xxhdpi")
class AutoScrollLargeTest {

    @Test
    fun theLargeSheetMovesByItself() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        Prefs.init(context)
        Prefs.quranLargeReading = true
        Prefs.quranContinuous = false
        Prefs.quranAutoScroll = 10
        val intent = android.content.Intent(context, QuranReaderActivity::class.java)
            .putExtra(QuranReaderActivity.EXTRA_SURAH, 2)
            .putExtra(QuranReaderActivity.EXTRA_AYAH, 1)
            .putExtra(QuranReaderActivity.EXTRA_PAGE, 2)
        val activity = Robolectric.buildActivity(QuranReaderActivity::class.java, intent).setup().get()
        shadowOf(Looper.getMainLooper()).idle()
        val root = activity.window.decorView
        root.measure(
            View.MeasureSpec.makeMeasureSpec(1080, View.MeasureSpec.EXACTLY),
            View.MeasureSpec.makeMeasureSpec(1900, View.MeasureSpec.EXACTLY)
        )
        root.layout(0, 0, 1080, 1900)
        shadowOf(Looper.getMainLooper()).idle()

        fun sheet(view: View): android.widget.ScrollView? {
            if (view is android.widget.ScrollView && view.visibility == View.VISIBLE) return view
            if (view is ViewGroup) for (i in 0 until view.childCount) sheet(view.getChildAt(i))?.let { return it }
            return null
        }
        val scroll = sheet(root) ?: throw AssertionError("the large reading sheet is not on the screen")
        assertTrue("it starts at the top", scroll.scrollY == 0)

        activity.startAutoScroll()
        ShadowLooper.idleMainLooper(1_500, TimeUnit.MILLISECONDS)
        shadowOf(Looper.getMainLooper()).idle()
        println("large sheet scrollY: ${scroll.scrollY}")
        assertTrue("the sheet moved by itself: ${scroll.scrollY}", scroll.scrollY > 0)
        activity.stopAutoScroll()
    }
}
