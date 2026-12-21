package com.gprayer.app

import android.content.Context
import android.media.MediaPlayer
import android.os.Looper
import android.text.Spannable
import android.text.style.BackgroundColorSpan
import android.view.View
import androidx.test.core.app.ApplicationProvider
import com.gprayer.app.core.AyahTimeline
import com.gprayer.app.core.Palette
import com.gprayer.app.core.Prefs
import com.gprayer.app.core.QuranAudio
import com.gprayer.app.ui.QuranReaderActivity
import com.gprayer.app.ui.views.WrittenPageView
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

/**
 * SPEC: on the reading screen itself, the verse being recited is washed whole - ayah level, from
 * the timings pack, never a word timing that does not exist - the wash moves with the sound, and
 * the page turns by itself when the recitation leaves the page.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33], qualifiers = "ar-rEG-w411dp-h891dp-xxhdpi")
class RecitationFollowTest {

    private class FakePlayer : MediaPlayer() {
        override fun setDataSource(path: String) {}
        override fun prepare() {}
        override fun start() {}
        override fun pause() {}
        override fun isPlaying(): Boolean = true
        override fun seekTo(msec: Int) {}
        override fun getCurrentPosition(): Int = 0
        override fun getDuration(): Int = 600_000
        override fun release() {}
        override fun setOnCompletionListener(listener: MediaPlayer.OnCompletionListener?) {}
        override fun setOnErrorListener(listener: MediaPlayer.OnErrorListener?) {}
        override fun setOnSeekCompleteListener(listener: MediaPlayer.OnSeekCompleteListener?) {}
    }

    private fun fakeFile(context: Context, surah: Int) {
        val file = QuranAudio.surahFile(context, "mishary-alafasy", surah)
        file.parentFile?.mkdirs()
        val bytes = ByteArray(400_000)
        bytes[0] = 'I'.code.toByte()
        bytes[1] = 'D'.code.toByte()
        bytes[2] = '3'.code.toByte()
        file.writeBytes(bytes)
    }

    private fun washedVerses(view: WrittenPageView, color: Int): Int {
        val text = view.pageText() as Spannable
        return text.getSpans(0, text.length, BackgroundColorSpan::class.java)
            .count { it.backgroundColor == color }
    }

    @Test
    fun thePageFollowsTheRecitationAndTurnsByItself() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        Prefs.init(context)
        Prefs.quranReciter = "mishary-alafasy"
        Prefs.quranContinuous = false
        Prefs.quranTwoPage = false
        fakeFile(context, 2)

        // the pack really carries this surah, verse by verse
        assertTrue("baqarah is timed", AyahTimeline.isTimed(context, "mishary-alafasy", 2))

        val intent = android.content.Intent(context, QuranReaderActivity::class.java)
            .putExtra(QuranReaderActivity.EXTRA_SURAH, 2)
            .putExtra(QuranReaderActivity.EXTRA_AYAH, 1)
            .putExtra(QuranReaderActivity.EXTRA_PAGE, com.gprayer.app.core.QuranPages.pageOf(context, 2, 1))
        val activity = Robolectric.buildActivity(QuranReaderActivity::class.java, intent).setup().get()
        shadowOf(Looper.getMainLooper()).idle()
        val root = activity.window.decorView
        root.measure(
            View.MeasureSpec.makeMeasureSpec(1080, View.MeasureSpec.EXACTLY),
            View.MeasureSpec.makeMeasureSpec(1900, View.MeasureSpec.EXACTLY)
        )
        root.layout(0, 0, 1080, 1900)
        shadowOf(Looper.getMainLooper()).idle()

        val page = activity.pageForTest()
        val view = activity.pageViewForTest() ?: throw AssertionError("no page on the screen")
        assertEquals("the reader opens on the first page of al-baqarah", 2, page)
        assertTrue("the page holds its first verse", view.holdsVerse(2, 1))

        val controller = activity.recitationForTest() as com.gprayer.app.core.MediaPlayerRecitationController
        controller.newPlayer = { FakePlayer() }
        controller.play(2, 1, 6)
        shadowOf(Looper.getMainLooper()).idle()
        assertTrue("a timed surah plays verse by verse", controller.state.perAyah)
        assertEquals("the sound starts at verse 1", 1, controller.state.ayah)

        val playingTint = (Palette.of(context).gold and 0x00FFFFFF) or (0x33 shl 24)
        assertEquals("one whole verse is washed, not a word", 1, washedVerses(view, playingTint))

        // the clock the controller really uses moves the wash on
        val seen = ArrayList<Int>()
        seen.add(controller.state.ayah)
        repeat(4) {
            controller.segmentClockFired()
            shadowOf(Looper.getMainLooper()).idle()
            seen.add(controller.state.ayah)
            assertEquals("still one verse washed", 1, washedVerses(view, playingTint))
        }
        println("verses recited: $seen")
        assertEquals("the sound walked the page's verses", listOf(1, 2, 3, 4, 5), seen)

        // the next verse is on the next page: the page turns by itself
        controller.segmentClockFired()
        shadowOf(Looper.getMainLooper()).idle()
        // the wash is painted once the turned page has been laid out: let that paint happen
        org.robolectric.shadows.ShadowLooper.idleMainLooper(400, java.util.concurrent.TimeUnit.MILLISECONDS)
        shadowOf(Looper.getMainLooper()).idle()
        println("after the page: verse ${controller.state.ayah} page ${activity.pageForTest()}")
        assertEquals("the recitation moved to verse 6", 6, controller.state.ayah)
        assertEquals("the page turned with the sound", 3, activity.pageForTest())
        val turned = activity.pageViewForTest()
        assertTrue("the new page holds the verse being recited", turned != null && turned.holdsVerse(2, 6))
        assertEquals("the verse being recited is washed whole on the new page", 1, washedVerses(turned!!, playingTint))
        controller.stop()
    }
}
