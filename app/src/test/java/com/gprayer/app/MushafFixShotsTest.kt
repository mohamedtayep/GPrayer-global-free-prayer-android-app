package com.gprayer.app

import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Canvas
import android.os.Looper
import android.view.View
import androidx.test.core.app.ApplicationProvider
import com.gprayer.app.core.AppTheme
import com.gprayer.app.core.Prefs
import com.gprayer.app.core.QuranPages
import com.gprayer.app.ui.AyahSheet
import com.gprayer.app.ui.MushafDownloadActivity
import com.gprayer.app.ui.MushafReaderActivity
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.FileOutputStream

/** The five fixes, each as the screen it changes. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33], qualifiers = "ar-rEG-w360dp-h720dp-hdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class MushafFixShotsTest {

    private fun shoot(view: View, name: String) {
        view.measure(
            View.MeasureSpec.makeMeasureSpec(540, View.MeasureSpec.EXACTLY),
            View.MeasureSpec.makeMeasureSpec(1080, View.MeasureSpec.EXACTLY)
        )
        view.layout(0, 0, 540, 1080)
        shadowOf(Looper.getMainLooper()).idle()
        val bitmap = Bitmap.createBitmap(540, 1080, Bitmap.Config.ARGB_8888)
        view.draw(Canvas(bitmap))
        FileOutputStream("/downloads/$name.png").use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
        bitmap.recycle()
    }

    private fun reader(page: Int, verse: String?, night: Boolean = false): MushafReaderActivity {
        val context = ApplicationProvider.getApplicationContext<Context>()
        Prefs.init(context)
        Prefs.language = "ar"
        Prefs.theme = if (night) AppTheme.DARK else AppTheme.WHITE
        val intent = Intent(context, MushafReaderActivity::class.java)
            .putExtra(MushafReaderActivity.EXTRA_PAGE, page)
        val activity = Robolectric.buildActivity(MushafReaderActivity::class.java, intent).setup().get()
        if (verse != null) activity.findViewById<com.gprayer.app.ui.views.MushafPageImageView>(R.id.pageImage).highlight = verse
        shadowOf(Looper.getMainLooper()).idle()
        return activity
    }

    @Test
    fun theJuzOfEveryPageFollowsTheRealBoundaries() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        Prefs.init(context)
        val expected = intArrayOf(
            1, 22, 42, 62, 82, 102, 121, 142, 162, 182, 201, 222, 242, 262, 282,
            302, 322, 342, 362, 382, 402, 422, 442, 462, 482, 502, 522, 542, 562, 582
        )
        for (juz in 1..30) {
            assertEquals("juz $juz starts on page", expected[juz - 1], QuranPages.juzStartPage(context, juz))
        }
        assertEquals(1, QuranPages.juzOfPage(context, 2))
        assertEquals(1, QuranPages.juzOfPage(context, 21))
        assertEquals(2, QuranPages.juzOfPage(context, 22))
        assertEquals(30, QuranPages.juzOfPage(context, 604))
    }

    @Test
    fun theFiveFixes() {
        shoot(reader(2, null).window.decorView, "fix-juz-page2")
        shoot(reader(3, "2:13").window.decorView, "fix-ayah-213")
        shoot(reader(3, "2:14").window.decorView, "fix-ayah-214")

        val context = ApplicationProvider.getApplicationContext<Context>()
        Prefs.init(context)
        Prefs.theme = AppTheme.WHITE
        val download = Robolectric.buildActivity(MushafDownloadActivity::class.java).setup().get()
        shadowOf(Looper.getMainLooper()).idle()
        shoot(download.window.decorView, "fix-parts")

        val activity = reader(3, null)
        AyahSheet(activity, com.gprayer.app.core.Palette.of(activity), 2, 13, 2).show()
        shadowOf(Looper.getMainLooper()).idle()
        val dialog = org.robolectric.shadows.ShadowDialog.getLatestDialog()
        if (dialog != null && dialog.isShowing) {
            shoot(dialog.window!!.decorView, "fix-words")
        }
        activity.findViewById<View>(R.id.btnDrawer).performClick()
        shadowOf(Looper.getMainLooper()).idle()
        shoot(activity.window.decorView, "fix-drawer")
    }
}
