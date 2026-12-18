package com.gprayer.app

import android.content.Context
import android.media.MediaPlayer
import android.text.Spannable
import android.text.style.BackgroundColorSpan
import android.widget.FrameLayout
import androidx.test.core.app.ApplicationProvider
import com.gprayer.app.core.AyahTimeline
import com.gprayer.app.core.MediaPlayerRecitationController
import com.gprayer.app.core.Palette
import com.gprayer.app.core.Prefs
import com.gprayer.app.core.QuranAudio
import com.gprayer.app.core.QuranPages
import com.gprayer.app.ui.RecitationHighlight
import com.gprayer.app.ui.views.WrittenPageView
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * SPEC: listening - the wash on the page follows the sound, verse by verse.
 *
 * The chain under test is the whole one, not a stand-in for it: the real controller, the real
 * timeline cut, the real [RecitationHighlight], and a real page of the mushaf. The clock's edge
 * (a verse's slice reaching its end) is fired where the controller's own timer fires it, so the
 * test fails if the wash stops moving, not just if a span goes missing.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33])
class RecitationSyncTest {

    private lateinit var context: Context

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
        Prefs.init(context)
        Prefs.quranReciter = "mishary-alafasy"
        fakeSurahFile(18)
    }

    /** A file that passes the app's own "this is a whole mp3" check, so play() starts. */
    private fun fakeSurahFile(surah: Int) {
        val file = QuranAudio.surahFile(context, "mishary-alafasy", surah)
        file.parentFile?.mkdirs()
        val bytes = ByteArray(400_000)
        bytes[0] = 'I'.code.toByte()
        bytes[1] = 'D'.code.toByte()
        bytes[2] = '3'.code.toByte()
        file.writeBytes(bytes)
    }


    /** Stands in for the real player: it reports itself playing and never ends on its own. */
    private class FakePlayer : MediaPlayer() {
        var position: Int = 0
        override fun setDataSource(path: String) {}
        override fun prepare() {}
        override fun start() {}
        override fun pause() {}
        override fun isPlaying(): Boolean = true
        override fun seekTo(msec: Int) {}
        override fun getCurrentPosition(): Int = position
        override fun release() {}
        override fun setOnCompletionListener(listener: MediaPlayer.OnCompletionListener?) {}
        override fun setOnErrorListener(listener: MediaPlayer.OnErrorListener?) {}
        override fun setOnSeekCompleteListener(listener: MediaPlayer.OnSeekCompleteListener?) {}
    }

    /** The colour the app washes the verse being played with, read from the same palette. */
    private val playingTint: Int
        get() = (Palette.of(context).gold and 0x00FFFFFF) or 0x33

    /** Where each wash of exactly this colour starts: the playing wash and the heard marks apart. */
    private fun tintStarts(view: WrittenPageView, color: Int): List<Int> {
        val text = view.pageText() as Spannable
        return text.getSpans(0, text.length, BackgroundColorSpan::class.java)
            .filter { it.backgroundColor == color }
            .map { text.getSpanStart(it) }
            .sorted()
    }

    @Test
    fun theWashFollowsTheSoundVerseByVerse() {
        // The surah is timed for the reciter the app plays by default, so verse by verse is on.
        assertTrue(AyahTimeline.isTimed(context, "mishary-alafasy", 18))
        assertNotNull(AyahTimeline.segment(context, "mishary-alafasy", 18, 1))

        val page = QuranPages.pageOf(context, 18, 1)
        val view = WrittenPageView(context)
        view.setPage(context, page, Palette.of(context))
        assertTrue(view.holdsVerse(18, 1))

        val root = FrameLayout(context)
        root.addView(view)
        val controller = MediaPlayerRecitationController(context)
        controller.newPlayer = { FakePlayer() }
        val highlight = RecitationHighlight(
            root,
            controller,
            pageOf = { s, a -> QuranPages.pageOf(context, s, a) },
            currentPage = { page },
            turnTo = { _, _ -> }
        )
        highlight.attach()

        controller.play(18, 1, 3)
        assertEquals(1, controller.state.ayah)
        assertTrue("a timed surah must be played verse by verse", controller.state.perAyah)
        assertTrue("the sound is running", controller.state.playing)
        assertEquals("verse 1 carries the wash", 1, tintStarts(view, playingTint).size)

        val firstStop = tintStarts(view, playingTint)
        controller.segmentClockFired()
        assertEquals("the sound moved on to verse 2", 2, controller.state.ayah)
        assertEquals("only one verse is washed at a time", 1, tintStarts(view, playingTint).size)
        assertTrue("the wash moved", tintStarts(view, playingTint) != firstStop)

        val secondStop = tintStarts(view, playingTint)
        controller.segmentClockFired()
        assertEquals(3, controller.state.ayah)
        assertEquals(1, tintStarts(view, playingTint).size)
        assertTrue("the wash moved again", tintStarts(view, playingTint) != secondStop)

        // The verses already heard keep their quieter mark, so the page shows the way back.
        val heard = (Palette.of(context).gold and 0x00FFFFFF) or 0x14
        assertEquals("two verses have been heard", 2, tintStarts(view, heard).size)
        controller.stop()
    }

    @Test
    fun theTimingPackCoversEverySurahNotJustTheOpening() {
        // The pack is per reciter and per surah: this guards the whole book, not one page.
        var timed = 0
        for (surah in 1..114) {
            if (AyahTimeline.isTimed(context, "mishary-alafasy", surah)) timed++
        }
        assertEquals("the default reciter is timed for every surah", 114, timed)

        // Al-Baqarah, verse 255: a surah and a verse far from the opening.
        val baqarah = AyahTimeline.segment(context, "mishary-alafasy", 2, 255)
        assertNotNull("2:255 has no timing", baqarah)
        assertTrue("2:255 has an empty slice", baqarah!!.endMs > baqarah.startMs)
    }

    @Test
    fun thePlayersOwnClockDecidesWhichVerseIsPlaying() {
        val page = QuranPages.pageOf(context, 18, 1)
        val view = WrittenPageView(context)
        view.setPage(context, page, Palette.of(context))
        val root = FrameLayout(context)
        root.addView(view)
        val player = FakePlayer()
        val controller = MediaPlayerRecitationController(context)
        controller.newPlayer = { player }
        RecitationHighlight(
            root,
            controller,
            pageOf = { s, a -> QuranPages.pageOf(context, s, a) },
            currentPage = { page },
            turnTo = { _, _ -> }
        ).attach()

        controller.play(18, 1, 3)
        assertEquals(1, controller.state.ayah)

        // The sound has moved into the middle of verse 2: reading the player's clock must move
        // the verse there, without waiting for any timer.
        val second = AyahTimeline.segment(context, "mishary-alafasy", 18, 2)!!
        player.position = ((second.startMs + second.endMs) / 2).toInt()
        controller.syncToPosition()
        assertEquals("the wash follows the player, not a timer", 2, controller.state.ayah)

        val third = AyahTimeline.segment(context, "mishary-alafasy", 18, 3)!!
        player.position = (third.startMs + 10).toInt()
        controller.syncToPosition()
        assertEquals(3, controller.state.ayah)
        controller.stop()
    }

    @Test
    fun anUntimedSurahIsNotWashedOnTheWrongVerse() {
        // 18 is timed; a reciter with no pack for this surah must not paint anything.
        Prefs.quranReciter = "no-such-reciter"
        val page = QuranPages.pageOf(context, 18, 1)
        val view = WrittenPageView(context)
        view.setPage(context, page, Palette.of(context))
        val root = FrameLayout(context)
        root.addView(view)
        val controller = MediaPlayerRecitationController(context)
        controller.newPlayer = { FakePlayer() }
        RecitationHighlight(
            root,
            controller,
            pageOf = { s, a -> QuranPages.pageOf(context, s, a) },
            currentPage = { page },
            turnTo = { _, _ -> }
        ).attach()

        controller.select(18, 1, 3)
        assertTrue("no pack means no verse by verse", !controller.state.perAyah)
        assertEquals(0, tintStarts(view, playingTint).size)
        controller.stop()
    }
}
