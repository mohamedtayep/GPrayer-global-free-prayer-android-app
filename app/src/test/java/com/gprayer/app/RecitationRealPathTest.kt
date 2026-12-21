package com.gprayer.app

import android.content.Context
import android.media.MediaPlayer
import androidx.test.core.app.ApplicationProvider
import com.gprayer.app.core.AyahTimeline
import com.gprayer.app.core.MediaPlayerRecitationController
import com.gprayer.app.core.Prefs
import com.gprayer.app.core.QuranAudio
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowLooper
import java.util.concurrent.TimeUnit

/**
 * SPEC: the wash follows the sound by the player's own clock, not by a test firing the verse's
 * edge. This runs the path a device runs: the position moves, the seek callback never comes, and
 * the ticker has to move the verse.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33])
class RecitationRealPathTest {

    private lateinit var context: Context

    /** A player whose clock moves with the test and which never reports a seek back. */
    private class MovingPlayer : MediaPlayer() {
        var position = 0
        override fun setDataSource(path: String) {}
        override fun prepare() {}
        override fun start() {}
        override fun pause() {}
        override fun isPlaying(): Boolean = true
        override fun seekTo(msec: Int) { /* the seek lands, but no callback is ever sent */ }
        override fun getCurrentPosition(): Int = position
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
        val file = QuranAudio.surahFile(context, "mishary-alafasy", 1)
        file.parentFile?.mkdirs()
        val bytes = ByteArray(400_000)
        bytes[0] = 'I'.code.toByte(); bytes[1] = 'D'.code.toByte(); bytes[2] = '3'.code.toByte()
        file.writeBytes(bytes)
    }

    @Test
    fun theWashMovesOnThePlayersOwnClock() {
        val cut = AyahTimeline.of(context, "mishary-alafasy", 1)
        assertTrue("fatiha is timed", cut.size >= 7)
        println("cut: " + cut.take(3))

        val controller = MediaPlayerRecitationController(context)
        val player = MovingPlayer()
        controller.newPlayer = { player }
        controller.play(1, 1, 7)
        assertEquals("it starts on the first verse", 1, controller.state.ayah)

        // the sound moves into the second verse: only the player's clock says so
        player.position = (cut[1].startMs + 200).toInt()
        ShadowLooper.idleMainLooper(1_200, TimeUnit.MILLISECONDS)
        shadowOf(android.os.Looper.getMainLooper()).idle()
        println("after the clock moved: verse ${controller.state.ayah} at ${player.position}")
        assertEquals("the wash follows the player's clock", 2, controller.state.ayah)

        // and into the third
        player.position = (cut[2].startMs + 200).toInt()
        ShadowLooper.idleMainLooper(1_200, TimeUnit.MILLISECONDS)
        shadowOf(android.os.Looper.getMainLooper()).idle()
        assertEquals("and keeps following it", 3, controller.state.ayah)
        controller.stop()
    }
}
