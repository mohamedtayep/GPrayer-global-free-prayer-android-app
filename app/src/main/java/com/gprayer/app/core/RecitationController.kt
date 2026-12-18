package com.gprayer.app.core

import android.content.Context
import android.media.MediaPlayer
import android.media.PlaybackParams
import android.os.Handler
import android.os.Looper

/**
 * What the recitation is doing at this moment. The bar and the reader draw from this and
 * nothing else, so there is one truth about which ayah is playing.
 */
data class RecitationState(
    val surah: Int = 0,
    val fromAyah: Int = 0,
    val toAyah: Int = 0,
    val ayah: Int = 0,
    val playing: Boolean = false,
    /** Stopped at the end of an ayah, waiting for the room to go quiet. */
    val waitingForGap: Boolean = false,
    /** 1-based round through the range. */
    val round: Int = 1,
    val rounds: Int = 1,
    /** 1-based play of the current ayah. */
    val ayahPlay: Int = 1,
    val ayahPlays: Int = 1,
    val speed: Float = 1f
) {
    val idle: Boolean get() = !playing && !waitingForGap
}

enum class RecitationError { NOT_DOWNLOADED, PLAYBACK_FAILED }

/**
 * The one way the app plays a recitation.
 *
 * Everything the reader and the memorisation screen need is here: a range of ayahs, how
 * many times each ayah repeats, how many times the range repeats, a pause after every ayah
 * that waits for the listener ("wait for the gap"), and the speed. Playback is from files
 * already on the device ([QuranAudio.file]); nothing is streamed, so the whole feature works
 * with the radio off.
 *
 * SPEC: day 11 - recitation player, offline, one ayah at a time.
 */
interface RecitationController {

    interface Listener {
        fun onState(state: RecitationState)
        /** The ayah's file played to its end (before any repeat is decided). */
        fun onAyahFinished(surah: Int, ayah: Int) {}
        fun onRangeFinished() {}
        fun onError(error: RecitationError, surah: Int, ayah: Int) {}
    }

    val state: RecitationState

    /** Plays [fromAyah]..[toAyah] of [surah]. Both ends are included. */
    fun play(surah: Int, fromAyah: Int, toAyah: Int = fromAyah)

    fun pause()
    fun resume()
    fun stop()

    /** 1.0, 1.25, 1.5 or 1.75. Applied to the ayah already playing as well. */
    fun setSpeed(speed: Float)

    /** How many times the whole range repeats; 1 means once. */
    fun setRepeatRange(count: Int)

    /** How many times each ayah repeats; 1 means once. */
    fun setRepeatAyah(count: Int)

    /** Pause at the end of every ayah and continue on [resume]. */
    fun setWaitForGap(enabled: Boolean)

    /** Steps the range selection while stopped, so the bar can be set up before playing. */
    fun select(surah: Int, fromAyah: Int, toAyah: Int)

    fun addListener(listener: Listener)
    fun removeListener(listener: Listener)

    companion object {
        val SPEEDS = floatArrayOf(1f, 1.25f, 1.5f, 1.75f)
        fun create(context: Context): RecitationController =
            MediaPlayerRecitationController(context.applicationContext)
    }
}

/**
 * The order of plays, with no audio in it: which ayah comes next and when the range is
 * done. Kept apart so it can be tested without a device.
 */
class RecitationSequence {

    var fromAyah: Int = 1
        private set
    var toAyah: Int = 1
        private set
    var rounds: Int = 1
        private set
    var ayahPlays: Int = 1
        private set

    var ayah: Int = 1
        private set
    var round: Int = 1
        private set
    var play: Int = 1
        private set

    fun start(fromAyah: Int, toAyah: Int, rounds: Int, ayahPlays: Int) {
        this.fromAyah = fromAyah.coerceAtLeast(1)
        this.toAyah = toAyah.coerceAtLeast(this.fromAyah)
        this.rounds = rounds.coerceAtLeast(1)
        this.ayahPlays = ayahPlays.coerceAtLeast(1)
        ayah = this.fromAyah
        round = 1
        play = 1
    }

    /**
     * Moves to the next play: the same ayah again, the next ayah, the first ayah of the next
     * round, or nothing. Returns false when the range has played as many times as asked.
     */
    fun next(): Boolean {
        if (play < ayahPlays) {
            play++
            return true
        }
        play = 1
        if (ayah < toAyah) {
            ayah++
            return true
        }
        if (round < rounds) {
            round++
            ayah = fromAyah
            return true
        }
        return false
    }

    /** The ayah that would play next, without moving. Used by the bar to preview the range. */
    fun peek(): Pair<Int, Int> = ayah to play
}

/**
 * MediaPlayer over the ayah files on the device. One file at a time: while ayah N plays,
 * ayah N is the one the reader highlights, which is the whole reason the files are kept
 * one per ayah.
 */
internal class MediaPlayerRecitationController(private val context: Context) : RecitationController {

    private val handler = Handler(Looper.getMainLooper())
    private var segmentEnd: Runnable? = null
    private val listeners = ArrayList<RecitationController.Listener>()
    private val sequence = RecitationSequence()

    private var player: MediaPlayer? = null
    private var speed = 1f
    private var repeatRange = 1
    private var repeatAyah = 1
    private var waitForGap = false
    private var waitingForGap = false
    private var surah = 0
    private var playing = false
    private var from = 0
    private var to = 0

    override var state: RecitationState = RecitationState()
        private set

    override fun play(surah: Int, fromAyah: Int, toAyah: Int) {
        release()
        val total = QuranMeta.ayahCounts[surah.coerceIn(1, QuranMeta.SURAH_COUNT) - 1]
        this.surah = surah.coerceIn(1, QuranMeta.SURAH_COUNT)
        from = fromAyah.coerceIn(1, total)
        to = toAyah.coerceIn(from, total)
        sequence.start(from, to, repeatRange, repeatAyah)
        waitingForGap = false
        startCurrent()
    }

    override fun select(surah: Int, fromAyah: Int, toAyah: Int) {
        if (playing || waitingForGap) return
        val safeSurah = surah.coerceIn(1, QuranMeta.SURAH_COUNT)
        val total = QuranMeta.ayahCounts[safeSurah - 1]
        this.surah = safeSurah
        from = fromAyah.coerceIn(1, total)
        to = toAyah.coerceIn(from, total)
        sequence.start(from, to, repeatRange, repeatAyah)
        publish()
    }

    override fun pause() {
        player?.let { if (it.isPlaying) it.pause() }
        playing = false
        publish()
    }

    override fun resume() {
        if (waitingForGap) {
            waitingForGap = false
            if (sequence.next()) startCurrent() else finishRange()
            return
        }
        val p = player ?: run { if (from > 0) startCurrent(); return }
        try {
            p.start()
            playing = true
        } catch (e: IllegalStateException) {
            playing = false
        }
        publish()
    }

    override fun stop() {
        release()
        waitingForGap = false
        playing = false
        publish()
    }

    override fun setSpeed(speed: Float) {
        this.speed = speed.coerceIn(0.5f, 2f)
        player?.let { applySpeed(it) }
        publish()
    }

    override fun setRepeatRange(count: Int) {
        repeatRange = count.coerceIn(1, 99)
        sequence.start(sequence.fromAyah, sequence.toAyah, repeatRange, repeatAyah)
        publish()
    }

    override fun setRepeatAyah(count: Int) {
        repeatAyah = count.coerceIn(1, 99)
        sequence.start(sequence.fromAyah, sequence.toAyah, repeatRange, repeatAyah)
        publish()
    }

    override fun setWaitForGap(enabled: Boolean) {
        waitForGap = enabled
        publish()
    }

    override fun addListener(listener: RecitationController.Listener) {
        if (!listeners.contains(listener)) listeners.add(listener)
    }

    override fun removeListener(listener: RecitationController.Listener) {
        listeners.remove(listener)
    }

    private fun startCurrent() {
        release()
        val ayah = sequence.ayah
        // SPEC: recitation is one file per surah; the ayah is a slice of it, taken from the
        // timings pack. Row 0 of the pack is the basmala and is never a verse.
        if (!QuranAudio.isDownloaded(context, Prefs.quranReciter, surah)) {
            playing = false
            publish()
            notify { it.onError(RecitationError.NOT_DOWNLOADED, surah, ayah) }
            return
        }
        val file = QuranAudio.surahFile(context, Prefs.quranReciter, surah)
        val segment = AyahTimings.segment(context, Prefs.quranReciter, surah, ayah)
        try {
            val mp = MediaPlayer()
            mp.setDataSource(file.absolutePath)
            mp.prepare()
            applySpeed(mp)
            if (segment != null) {
                mp.seekTo(segment.startMs.toInt())
                scheduleSegmentEnd(segment)
            }
            mp.setOnCompletionListener { onAyahComplete() }
            mp.setOnErrorListener { _, _, _ ->
                playing = false
                publish()
                notify { it.onError(RecitationError.PLAYBACK_FAILED, surah, sequence.ayah) }
                true
            }
            player = mp
            mp.start()
            playing = true
            publish()
        } catch (e: Exception) {
            player = null
            playing = false
            publish()
            notify { it.onError(RecitationError.PLAYBACK_FAILED, surah, ayah) }
        }
    }

    /** Stops the slice at the verse's end, so the next ayah starts where this one ends. */
    private fun scheduleSegmentEnd(segment: AyahTimings.Segment) {
        segmentEnd?.let { handler.removeCallbacks(it) }
        val length = (segment.endMs - segment.startMs).coerceAtLeast(200L)
        val runnable = Runnable {
            if (playing) {
                playing = false
                onAyahComplete()
            }
        }
        segmentEnd = runnable
        handler.postDelayed(runnable, (length / speed).toLong())
    }

    private fun applySpeed(mp: MediaPlayer) {
        try {
            mp.playbackParams = PlaybackParams().setSpeed(speed).setPitch(1f)
        } catch (e: Exception) {
            // Some devices refuse the parameter set; the ayah still plays at 1x.
        }
    }

    private fun onAyahComplete() {
        val finished = sequence.ayah
        playing = false
        notify { it.onAyahFinished(surah, finished) }
        if (waitForGap) {
            waitingForGap = true
            publish()
            return
        }
        if (sequence.next()) startCurrent() else finishRange()
    }

    private fun finishRange() {
        release()
        waitingForGap = false
        playing = false
        publish()
        notify { it.onRangeFinished() }
    }

    private fun release() {
        segmentEnd?.let { handler.removeCallbacks(it) }
        segmentEnd = null
        val p = player ?: return
        player = null
        try {
            p.setOnCompletionListener(null)
            p.setOnErrorListener(null)
            if (p.isPlaying) p.stop()
            p.reset()
            p.release()
        } catch (e: Exception) {
            // Already gone.
        }
    }

    private fun publish() {
        val next = RecitationState(
            surah = surah,
            fromAyah = sequence.fromAyah,
            toAyah = sequence.toAyah,
            ayah = sequence.ayah,
            playing = playing,
            waitingForGap = waitingForGap,
            round = sequence.round,
            rounds = sequence.rounds,
            ayahPlay = sequence.play,
            ayahPlays = sequence.ayahPlays,
            speed = speed
        )
        state = next
        notify { it.onState(next) }
    }

    private inline fun notify(crossinline block: (RecitationController.Listener) -> Unit) {
        if (listeners.isEmpty()) return
        val snapshot = ArrayList(listeners)
        val run = Runnable { for (l in snapshot) block(l) }
        if (Looper.myLooper() == Looper.getMainLooper()) run.run() else handler.post(run)
    }
}
