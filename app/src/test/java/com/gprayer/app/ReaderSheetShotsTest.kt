package com.gprayer.app

import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Canvas
import android.view.View
import androidx.test.core.app.ApplicationProvider
import com.gprayer.app.core.Prefs
import com.gprayer.app.core.QuranPages
import com.gprayer.app.ui.QuranReaderActivity
import com.gprayer.app.ui.ReaderSheet
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.FileOutputStream

/** Renders the reader's own controls, so the settings rows and the globe can be looked at. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33], qualifiers = "ar-rEG-w411dp-h891dp-xxhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class ReaderSheetShotsTest {

    private fun shoot(name: String, night: Boolean = false, prepare: (QuranReaderActivity) -> Unit) {
        val context = ApplicationProvider.getApplicationContext<Context>()
        Prefs.init(context)
        Prefs.nightTheme = night
        Prefs.quranContinuous = false
        val intent = Intent(context, QuranReaderActivity::class.java)
            .putExtra(QuranReaderActivity.EXTRA_SURAH, 2)
            .putExtra(QuranReaderActivity.EXTRA_AYAH, 1)
            .putExtra(QuranReaderActivity.EXTRA_PAGE, QuranPages.pageOf(context, 2, 1))
        val activity = Robolectric.buildActivity(QuranReaderActivity::class.java, intent).setup().get()
        shadowOf(android.os.Looper.getMainLooper()).idle()
        prepare(activity)
        shadowOf(android.os.Looper.getMainLooper()).idle()
        val root: View = activity.window.decorView
        root.measure(
            View.MeasureSpec.makeMeasureSpec(1080, View.MeasureSpec.EXACTLY),
            View.MeasureSpec.makeMeasureSpec(1900, View.MeasureSpec.EXACTLY)
        )
        root.layout(0, 0, 1080, 1900)
        shadowOf(android.os.Looper.getMainLooper()).idle()
        val bitmap = Bitmap.createBitmap(1080, 1900, Bitmap.Config.ARGB_8888)
        root.draw(Canvas(bitmap))
        FileOutputStream("/tmp/shot-$name.png").use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
    }

    @Test
    fun readingSettings() = shoot("sheet-settings") { it.openSheet(ReaderSheet.TAB_SETTINGS) }

    @Test
    fun autoReadRunning() = shoot("sheet-autoread") {
        it.toggleAutoScroll()
        it.openSheet(ReaderSheet.TAB_SETTINGS)
    }

    @Test
    fun marksTab() = shoot("sheet-marks") { it.openSheet(ReaderSheet.TAB_MARKS) }

    @Test
    fun readerBar() = shoot("reader-bar") { }

    /** The page itself, with the frame and the surah band, at a 360dp phone. */
    @Test
    fun readerPage() = shoot("reader-page") { }

    /** The same page in the app's Arabic: the Quran's own text, no translation in the way. */
    @Test
    fun readerPageArabic() = shoot("reader-page-ar") {
        Prefs.language = "ar"
        Prefs.translationOn = false
        Prefs.translationPrimary = false
        it.reloadPage()
    }

    @Test
    fun readerBarNight() = shoot("reader-bar-night", night = true) { }

    @Test
    fun readerTail() = shoot("reader-tail") { it.setChrome(false) }
}
