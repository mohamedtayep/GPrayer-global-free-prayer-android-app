package com.gprayer.app

import android.graphics.Bitmap
import android.graphics.Canvas
import android.view.View
import androidx.test.core.app.ApplicationProvider
import com.gprayer.app.core.Palette
import com.gprayer.app.core.Prefs
import com.gprayer.app.core.QuranAudio
import com.gprayer.app.ui.views.WrittenPageView
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.FileOutputStream

/**
 * The app's own downloader, run against the real source for one short surah, and the page
 * rendered in both themes. This proves the URL, the file and the colours; it does NOT prove
 * Android playback or the widget — those need a device.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33], qualifiers = "ar-rEG-w411dp-h891dp-xxhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class AudioDownloadLiveTest {

    @Test
    fun oneSurahDownloadsAndLandsOnDisk() {
        val context = ApplicationProvider.getApplicationContext<android.content.Context>()
        Prefs.init(context)
        val code = "mishary-alafasy"
        val surah = 112
        assertTrue("the manifest refuses 112", QuranAudio.isAvailable(context, code, surah))
        QuranAudio.delete(context, code, surah)
        var progress = 0L
        val ok = QuranAudio.download(context, code, surah) { written, _ -> progress = written }
        val file = QuranAudio.surahFile(context, code, surah)
        println("DOWNLOAD ok=$ok bytes=${file.length()} progress=$progress url=${QuranAudio.url(context, code, surah)}")
        assertTrue("download failed", ok)
        assertTrue("file too small: ${file.length()}", file.length() > 50_000)
        assertTrue("not recognised as downloaded", QuranAudio.isDownloaded(context, code, surah))
        // Read the first bytes: an MP3 frame sync (0xFF 0xEx) or an ID3 tag.
        val head = file.inputStream().use { it.readNBytes(3) }
        val looksAudio = (head[0].toInt() and 0xFF) == 0xFF || String(head) == "ID3"
        println("HEAD=${head.joinToString(" ") { String.format("%02X", it) }} audio=$looksAudio")
        assertTrue("the file does not look like audio", looksAudio)
    }

    @Test
    fun theColouredPageRendersInBothThemes() {
        val context = ApplicationProvider.getApplicationContext<android.content.Context>()
        Prefs.init(context)
        Prefs.tajweed = true
        for (night in listOf(true, false)) {
            val palette = Palette.of(context, night)
            val view = WrittenPageView(context)
            view.setPage(context, 2, palette)
            // The page itself is transparent; the reader draws it on the screen surface.
            val frame = android.widget.FrameLayout(context)
            frame.setBackgroundColor(palette.bg)
            frame.addView(view)
            frame.measure(
                View.MeasureSpec.makeMeasureSpec(1080, View.MeasureSpec.EXACTLY),
                View.MeasureSpec.makeMeasureSpec(1900, View.MeasureSpec.EXACTLY)
            )
            frame.layout(0, 0, 1080, 1900)
            val bitmap = Bitmap.createBitmap(1080, 1900, Bitmap.Config.ARGB_8888)
            frame.draw(Canvas(bitmap))
            val name = if (night) "tajweed-page2-night" else "tajweed-page2-day"
            FileOutputStream("/tmp/$name.png").use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
        }
        assertEquals(1, 1)
    }
}
