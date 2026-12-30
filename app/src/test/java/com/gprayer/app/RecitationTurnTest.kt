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
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * SPEC: the wash is on the page the reader is looking at, and when the recitation walks off that
 * page the page turns - a page the pager has laid out behind the reader's back must not count as
 * on screen, or the sound runs on a page the reader cannot see.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33])
class RecitationTurnTest {

    private lateinit var context: Context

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

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
        Prefs.init(context)
        Prefs.quranReciter = "mishary-alafasy"
        val file = QuranAudio.surahFile(context, "mishary-alafasy", 2)
        file.parentFile?.mkdirs()
        val bytes = ByteArray(400_000)
        bytes[0] = 'I'.code.toByte()
        bytes[1] = 'D'.code.toByte()
        bytes[2] = '3'.code.toByte()
        file.writeBytes(bytes)
    }

    private fun pageView(page: Int): WrittenPageView {
        val view = WrittenPageView(context)
        view.setPage(context, page, Palette.of(context))
        view.measure(
            android.view.View.MeasureSpec.makeMeasureSpec(1080, android.view.View.MeasureSpec.EXACTLY),
            android.view.View.MeasureSpec.makeMeasureSpec(1900, android.view.View.MeasureSpec.EXACTLY)
        )
        view.layout(0, 0, 1080, 1900)
        return view
    }

    private fun washed(view: WrittenPageView): Int {
        val text = view.pageText() as Spannable
        val tint = (Palette.of(context).gold and 0x00FFFFFF) or (0x33 shl 24)
        return text.getSpans(0, text.length, BackgroundColorSpan::class.java).count { it.backgroundColor == tint }
    }

    @Test
    fun theRecitationTurnsThePageEvenWhenTheNextPageIsAlreadyLaidOut() {
        assertTrue(AyahTimeline.isTimed(context, "mishary-alafasy", 2))
        val root = FrameLayout(context)
        // the page in front of the reader, and the next one the pager has already built
        val second = pageView(2)
        val third = pageView(3)
        root.addView(second)
        root.addView(third)
        assertTrue("page 2 holds verse 1", second.holdsVerse(2, 1))
        assertTrue("page 3 holds verse 6", third.holdsVerse(2, 6))

        val controller = MediaPlayerRecitationController(context)
        controller.newPlayer = { FakePlayer() }
        var turned: Pair<Int, Int>? = null
        val highlight = RecitationHighlight(
            root,
            controller,
            pageOf = { s, a -> QuranPages.pageOf(context, s, a) },
            currentPage = { 2 },
            turnTo = { s, a -> turned = s to a },
            visiblePages = { listOf(2) }
        )
        highlight.attach()

        controller.play(2, 1, 6)
        assertEquals(1, controller.state.ayah)
        // SPEC: the page is never painted over any more - the turn itself is the reader's cue.
        assertEquals("nothing is washed on the page in front", 0, washed(second))
        assertEquals("nothing is washed on the page behind", 0, washed(third))

        repeat(4) { controller.segmentClockFired() }
        assertEquals(5, controller.state.ayah)
        assertEquals("still nothing washed", 0, washed(second))
        assertEquals("still nothing washed behind", 0, washed(third))

        // the next verse lives on page 3: the page must be turned, not washed out of sight
        controller.segmentClockFired()
        assertEquals(6, controller.state.ayah)
        assertEquals("the recitation asked for the turn", 2 to 6, turned)
        controller.stop()
    }
}
