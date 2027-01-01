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
    val speed: Float = 1f,
    /**
     * True when the recitation follows the recording verse by verse. False when this reciter's
     * surah has no usable cut: the recording then plays whole, and nothing is highlighted
     * verse by verse, because a wrong highlight is worse than none.
     */
    val perAyah: Boolean = true,
    /** التوقيتات متاحة للسورة دي مع القارئ ده — يعني التشغيل يبدأ من الآية المختارة. */
    val timed: Boolean = false,
    /**
     * فيه ملف متحمّل فعلاً (واقف أو شغال). `idle` القديمة كانت `!playing && !waitingForGap`،
     * يعني المشغّل **الواقف** كان بيتعامل كأنه فاضي، فأي تحريك للصفحة كان بيرجّع المقطع
     * لأول آية في الصفحة — وده كان عيب «العنوان بيرجع لأول آية».
     */
    val loaded: Boolean = false
) {
    val idle: Boolean get() = !playing && !waitingForGap
}

enum class RecitationError {
    NOT_DOWNLOADED,
    PLAYBACK_FAILED,

    /**
     * القارئ ده مش متقسم لآيات في حزمة التوقيتات، فمفيش seek لآية معيّنة — التشغيل بيبدأ من
     * أول السورة، والواجهة لازم تقول ده للمستخدم بدل ما تسكت.
     */
    NO_VERSE_TIMING
}

/**
 * The one way the app plays a recitation.
 *
 * Everything the reader and the memorisation screen need is here: a range of ayahs, how
 * many times each ayah repeats, how many times the range repeats, a pause after every ayah
 * that waits for the listener ("wait for the gap"), the speed, and jumping to a verse
 * without losing the passage.
 *
 * Playback is from files already on the device ([QuranAudio.surahFile]); nothing is streamed,
 * so the whole feature works with the radio off.
 *
 * SPEC: listening tab - recitation player, offline, ayah by ayah.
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

    /**
     * Moves to [ayah] and carries on from there, keeping the passage: while playing this
     * restarts the sound at that verse; while stopped it only moves the selection.
     */
    fun jumpTo(ayah: Int)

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

    /** Where the sound is in the surah file right now, for the reader's own diagnostic line. */
    fun positionMs(): Long

    /** طول التسجيل الحالي بالمللي ثانية، أو ٠ لو لسه مش معروف. */
    fun durationMs(): Long

    /**
     * بند ٥٤: بتحرّك الصوت جوه ملف الآية اللي شغالة دلوقتي (شريط التقدم في المشغّل الكامل).
     * الشريط بيقيس ملف الآية نفسها، فالتحريك جواه هو اللي بيعكس اللي المستخدم شايفه.
     */
    fun seekToMs(ms: Long) {}

    fun addListener(listener: Listener)
    fun removeListener(listener: Listener)

    companion object {
        val SPEEDS = floatArrayOf(1f, 1.25f, 1.5f, 1.75f)
        fun create(context: Context): RecitationController =
            MediaPlayerRecitationController(context.applicationContext)

        /**
         * قرار محمد (٢٩ ديسمبر): نسخة واحدة للعملية كلها. قبل كده كل شاشة كانت بتعمل
         * controller جديد، فلما الشاشة تتقفل الصوت يروح معاها ومفيش حاجة تقدر توقفه.
         * الخدمة والشاشات بقوا بيمسكوا نفس النسخة.
         */
        @Volatile
        private var shared: RecitationController? = null

        fun shared(context: Context): RecitationController {
            shared?.let { return it }
            synchronized(this) {
                shared?.let { return it }
                val made = create(context)
                shared = made
                return made
            }
        }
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

    /** Moves to [ayah] inside the current passage, first play of it, same round. */
    fun seek(ayah: Int) {
        this.ayah = ayah.coerceIn(fromAyah, toAyah)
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
 * MediaPlayer over the surah files on the device, cut into verses by [AyahTimeline].
 *
 * One file per surah, one verse at a time: while verse N plays, verse N is the one the reader
 * highlights, and the next verse starts exactly where this one ends. Each finished verse is
 * written to [ListeningProgress], and the verse being played is the one "carry on from here"
 * offers later.
 */
internal class MediaPlayerRecitationController(private val context: Context) : RecitationController {

    /**
     * قرار محمد (٢٩ ديسمبر): الأذان له الأولوية على التلاوة. بنطلب تركيز الصوت، ولو الأذان
     * (أو أي حاجة تانية) خدته مؤقتًا بنوقف ونرجع لوحدنا لما يخلص — إلا لو المستخدم وقف
     * التلاوة بنفسه في الوقت ده، فمفيش رجوع.
     */
    private val audioManager =
        context.getSystemService(Context.AUDIO_SERVICE) as? android.media.AudioManager
    private var focusRequest: android.media.AudioFocusRequest? = null
    private var resumeOnFocusGain = false

    private val focusListener = android.media.AudioManager.OnAudioFocusChangeListener { change ->
        when (change) {
            android.media.AudioManager.AUDIOFOCUS_LOSS -> {
                resumeOnFocusGain = false
                stop()
            }
            android.media.AudioManager.AUDIOFOCUS_LOSS_TRANSIENT,
            android.media.AudioManager.AUDIOFOCUS_LOSS_TRANSIENT_CAN_DUCK -> {
                if (playing) {
                    resumeOnFocusGain = true
                    runCatching { player?.pause() }
                    playing = false
                    publish()
                }
            }
            android.media.AudioManager.AUDIOFOCUS_GAIN -> {
                if (resumeOnFocusGain) {
                    resumeOnFocusGain = false
                    runCatching { player?.start() }
                    playing = true
                    publish()
                }
            }
        }
    }

    private fun requestFocus() {
        val manager = audioManager ?: return
        runCatching {
            if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.O) {
                val attrs = android.media.AudioAttributes.Builder()
                    .setUsage(android.media.AudioAttributes.USAGE_MEDIA)
                    .setContentType(android.media.AudioAttributes.CONTENT_TYPE_SPEECH)
                    .build()
                val request = android.media.AudioFocusRequest
                    .Builder(android.media.AudioManager.AUDIOFOCUS_GAIN)
                    .setAudioAttributes(attrs)
                    .setOnAudioFocusChangeListener(focusListener)
                    .build()
                focusRequest = request
                manager.requestAudioFocus(request)
            } else {
                @Suppress("DEPRECATION")
                manager.requestAudioFocus(
                    focusListener,
                    android.media.AudioManager.STREAM_MUSIC,
                    android.media.AudioManager.AUDIOFOCUS_GAIN
                )
            }
        }
    }

    private fun abandonFocus() {
        val manager = audioManager ?: return
        runCatching {
            if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.O) {
                focusRequest?.let { manager.abandonAudioFocusRequest(it) }
            } else {
                @Suppress("DEPRECATION")
                manager.abandonAudioFocus(focusListener)
            }
            focusRequest = null
        }
    }

    private val handler = Handler(Looper.getMainLooper())

    /** How often the player's own clock is read to place the wash. */
    private val TICK_MS = 200L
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
    /**
     * اللاعب جاهز (prepare/onPrepared خلص). أي قراءة للزمن قبله بتطبع
     * «getDuration in wrong state» وتولّد مئات السطور في اللوج لأن الشريط بيقرا مرتين
     * في الثانية — فبنرجّع صفر بدل ما نسأل لاعب مش جاهز.
     */
    private var prepared = false
    private var from = 0
    private var to = 0
    private var perAyah = true
    private var segment: AyahTimeline.Segment? = null
    private var savedSurah = 0
    private var savedAyah = 0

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

    override fun positionMs(): Long = try {
        if (!prepared) 0L else player?.currentPosition?.toLong() ?: 0L
    } catch (e: IllegalStateException) {
        0L
    }

    /** طول الملف اللي شغال دلوقتي — بيتعرض جنب الموضع في شريط المشغّل. */
    // مدة الستريم بتتقدّر أول ما يبدأ البافر ويعدّلها اللاعب بعدها؛ بنمسك أكبر مدة شفناها
    // عشان العدّاد الكلي ماينقصش في نص التشغيل (٣٦:٣٧ ← ١١:٥٠)
    private var knownDurationMs = 0L

    override fun durationMs(): Long {
        if (!prepared) return knownDurationMs
        val now = try {
            player?.duration?.toLong() ?: 0L
        } catch (e: IllegalStateException) {
            0L
        }
        if (now > knownDurationMs) knownDurationMs = now
        return knownDurationMs
    }

    override fun seekToMs(ms: Long) {
        if (!prepared) return
        runCatching { player?.seekTo(ms.coerceAtLeast(0L).toInt()) }
        publish()
    }

    override fun jumpTo(ayah: Int) {
        if (surah == 0) return
        val total = QuranMeta.ayahCounts[surah.coerceIn(1, QuranMeta.SURAH_COUNT) - 1]
        val target = ayah.coerceIn(1, total)
        if (!playing && !waitingForGap) {
            from = minOf(from.coerceAtLeast(1), target)
            to = maxOf(to, target)
            sequence.start(from, to, repeatRange, repeatAyah)
            sequence.seek(target)
            publish()
            return
        }
        if (target !in from..to) {
            from = minOf(from, target)
            to = maxOf(to, target)
        }
        sequence.start(from, to, repeatRange, repeatAyah)
        sequence.seek(target)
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
        segment = AyahTimeline.segment(context, Prefs.quranReciter, safeSurah, from)
        perAyah = segment != null
        publish()
    }

    override fun pause() {
        stopSegmentClock()
        stopTicker()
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
        val p = player
        if (p == null) {
            if (surah > 0 && sequence.ayah > 0) startCurrent()
            return
        }
        try {
            p.start()
            playing = true
            // The verse clock is read from the player, so it has to run again after a pause;
            // without this the wash stayed on the verse the sound was paused at.
            startTicker()
            scheduleSegmentEnd()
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
        // التلاوة اتقفت بقرار المستخدم: الإشعار والخدمة وتركيز الصوت يقفلوا معاها.
        resumeOnFocusGain = false
        abandonFocus()
        RecitationService.stop(context)
    }

    override fun setSpeed(speed: Float) {
        // The pending clock was computed for the old speed; re-arm it so the verse does not
        // overrun while the sound has already moved on.
        this.speed = speed.coerceIn(0.5f, 2f)
        player?.let { applySpeed(it) }
        // The clock runs on wall time, so a speed change moves the end of the verse with it.
        if (playing) scheduleSegmentEnd()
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

    /**
     * The player this controller builds. Production builds a real [MediaPlayer]; a test that
     * proves the wash follows the sound builds a stand-in, so the verse-by-verse clock can be
     * run without a real recording on the device.
     */
    internal var newPlayer: () -> MediaPlayer = { MediaPlayer() }

    private fun startCurrent() {
        release()
        knownDurationMs = 0L
        val ayah = sequence.ayah
        val code = Prefs.quranReciter
        // «المستخدم مش لازم ينزّل الأول»: السورة اللي مش على الجهاز بتشتغل من الشبكة على طول،
        // زي وضع صفحات المصحف. الضغطة عمرها ما تتبلع في صمت.
        val onDevice = AudioLibrary.isReady(context, code, surah)
        val remote = if (onDevice) null else com.gprayer.app.core.QuranAudio.url(context, code, surah)
        if (!onDevice && remote == null) {
            playing = false
            perAyah = false
            segment = null
            publish()
            notify { it.onError(RecitationError.NOT_DOWNLOADED, surah, ayah) }
            return
        }
        // في الستريم مفيش قطع لكل آية: لاعب واحد للسورة كلها، والآية بتتغيّر من تايم لاين
        // السورة. لاعب جديد لكل آية على الشبكة = وقفة وقطع بعد ثواني.
        // القطع بيتحسب في الحالتين: على الشبكة محتاجينه عشان نبدأ من الآية المختارة
        // (كارت «كمّل» بيدخل على نص السورة)، مش عشان نقطع لكل آية.
        val cut = AyahTimeline.segment(context, code, surah, ayah)
        // عيب ٣١ ديسمبر: الستريم كان بياخد segment = null، فالقرّاء يقولوا «التظليل مش
        // متاح» لكل قارئ على الشبكة رغم إن التوقيتات موجودة. التظليل بيتبع التايم لاين
        // والملف بيتنقل لموضع الآية تحت (seekTo cut.startMs) في الحالتين؛ القطع لكل آية
        // (perAyah) يفضل على الجهاز بس لأن الستريم مش بيتقطع.
        segment = cut
        perAyah = onDevice && cut != null
        // من غير تايم لاين على الشبكة الصوت هيبدأ من أول السورة فعلًا، فالنطاق لازم يبدأ من ١
        // عشان الرقم والتظليل يتبعوا اللي بيتسمع مش الآية اللي اتطلبَت
        // عيب محمد (٢٩ ديسمبر): الآية اللي المستخدم اختارها لازم تفضل محفوظة عبر التنزيل.
        // قبل كده كان النطاق بيترجع لأول السورة **قبل** ما التوقيتات توصل، فالكولباك يقرا
        // sequence.ayah = ١ ويـseek لأول السورة — والآية المختارة تضيع.
        val wanted = ayah
        if (cut == null) {
            // مفيش توقيتات مدمجة: بنطلب توقيتات السورة للقارئ ده (تتنزّل مرة وتتخزن)،
            // ولما توصل بنبدأ من الآية اللي اتطلبت فعلًا ونظلل عليها.
            val rec = runCatching { QuranAudio.reciter(context, code) }.getOrNull()
            val asked = rec?.recitationCode ?: ""
            val atSurah = surah
            ReciterTimings.ensure(context, code, asked, surah) { ok ->
                // المستخدم ممكن يكون غيّر السورة أو القارئ قبل ما التنزيل يخلص
                if (surah != atSurah) return@ensure
                if (ok) {
                    AyahTimeline.forget()
                    val fresh = runCatching {
                        AyahTimeline.segment(context, code, surah, wanted)
                    }.getOrNull()
                    if (fresh != null) {
                        // النطاق يبدأ من الآية المطلوبة، والقفز لموضعها في الملف
                        from = minOf(from.coerceAtLeast(1), wanted)
                        sequence.start(from, to, repeatRange, repeatAyah)
                        sequence.seek(wanted)
                        segment = fresh
                        perAyah = true
                        runCatching { player?.seekTo(fresh.startMs.toInt()) }
                        if (playing) scheduleSegmentEnd(fresh.startMs)
                        publish()
                    }
                } else if (wanted > 1) {
                    // مفيش توقيتات ولا شبكة: بنبدأ من أول السورة وبنقولها للمستخدم.
                    sequence.start(1, to, repeatRange, repeatAyah)
                    notify { it.onError(RecitationError.NO_VERSE_TIMING, surah, wanted) }
                    publish()
                }
            }
        }
        try {
            val mp = newPlayer()
            mp.setOnCompletionListener { onAyahComplete() }
            mp.setOnErrorListener { _, _, _ ->
                playing = false
                publish()
                notify { it.onError(RecitationError.PLAYBACK_FAILED, surah, sequence.ayah) }
                true
            }
            player = mp
            if (cut != null) {
                // The verse starts where its slice starts, and the end of the slice is the
                // end of the verse: the clock is set once the seek has landed.
                mp.setOnSeekCompleteListener { if (onDevice) scheduleSegmentEnd() }
            }
            val beginPlayback = {
                // حرس المطابقة (SPEC محمد، ٢٩ ديسمبر): التوقيتات لازم تكون على نفس الملف الصوتي.
                // بنقارن مدة الملف الحقيقي بآخر endMs في التوقيتات؛ فرق أكبر من ١.٥ ثانية معناه
                // نسخة تانية من الملف → التظليل يتوقف للقارئ ده بدل ما يزحلق.
                if (cut != null) {
                    // المعيار (SPEC محمد): (١) الصوت والتوقيت من نفس كود التسجيل — مضمون لأن
                    // المانيفست والتوقيتات بيتبنوا من نفس الـAPI، (٢) آخر endMs لازم يكون جوه
                    // مدة الملف (الصمت في آخر الملف مش اختلاف نسخة)، (٣) عدد الآيات لازم يطابق.
                    val actual = runCatching { mp.duration.toLong() }.getOrDefault(0L)
                    val expected = runCatching {
                        AyahTimeline.of(context, code, surah).lastOrNull()?.endMs ?: 0L
                    }.getOrDefault(0L)
                    val count = runCatching { AyahTimeline.of(context, code, surah).size }.getOrDefault(0)
                    val wantCount = QuranMeta.ayahCounts[surah.coerceIn(1, QuranMeta.SURAH_COUNT) - 1]
                    val bad = (actual > 0 && expected > actual + 2000L) || (count > 0 && count != wantCount)
                    if (bad) {
                        android.util.Log.w(
                            "GPrayerRects",
                            "timings do not match the audio for " + code + " surah " + surah +
                                ": audio " + actual + "ms, timings " + expected + "ms - wash off"
                        )
                        segment = null
                        perAyah = false
                        notify { it.onError(RecitationError.NO_VERSE_TIMING, surah, ayah) }
                    }
                }
                runCatching { applySpeed(mp) }
                // البدء من نص السورة: بننقل للآية المختارة على الجهاز وعلى الشبكة
                if (cut != null) runCatching { mp.seekTo(cut.startMs.toInt()) }
                // بند ١٥ (مراجعة ١ يناير): RadioPlayer ميت — مفيش أي واجهة في التطبيق بتشغّله،
                // فالنداء ده كان بيوهم إن فيه راديو بيتقفل. اتشال؛ لو رجع الراديو يوم،
                // النداء يرجع مع الواجهة اللي بتشغّله.
                // عيب حرج (٢ يناير): الراديو والتلاوة كانوا بيشتغلوا مع بعض — صوتين.
                // التلاوة لازم تقفل الراديو الأول (خدمة مستقلة بمشغّل خاص بيها).
                runCatching { com.gprayer.app.radio.RadioService.stop(context) }
                requestFocus()
                mp.start()
                playing = true
                // الصوت بقى شغال: خدمة في المقدمة عشان يكمّل والتطبيق في الخلفية.
                RecitationService.start(context)
                startTicker()
                // Armed twice on purpose: once from the slice itself, so the clock runs even on a
                // device that never reports the seek back, and once from the seek callback.
                if (onDevice && cut != null) scheduleSegmentEnd(cut.startMs) else stopSegmentClock()
                // على الشبكة النقل ممكن يتوه قبل ما البافر يتملى: محاولة تانية بعد ثانية
                if (!onDevice && cut != null) {
                    handler.postDelayed({
                        runCatching {
                            if (mp.currentPosition < cut.startMs - 2000L) mp.seekTo(cut.startMs.toInt())
                        }
                    }, 1200L)
                }
                publish()
            }
            if (onDevice) {
                mp.setDataSource(AudioLibrary.file(context, code, surah).absolutePath)
                mp.prepare()
                if (durationIsWrong(code, surah, mp.duration.toLong())) {
                    stop()
                    notify { it.onError(RecitationError.PLAYBACK_FAILED, surah, ayah) }
                    return
                }
                prepared = true
                beginPlayback()
            } else {
                // من الشبكة: بنستنى الـprepare، وبعدها بنشغّل. الزر بيتغيّر من publish.
                mp.setDataSource(remote)
                mp.setOnPreparedListener {
                    if (durationIsWrong(code, surah, it.duration.toLong())) {
                        stop()
                        notify { listener -> listener.onError(RecitationError.PLAYBACK_FAILED, surah, ayah) }
                        return@setOnPreparedListener
                    }
                    prepared = true
                    beginPlayback()
                }
                mp.prepareAsync()
                playing = true
                publish()
            }
        } catch (e: Exception) {
            player = null
            playing = false
            publish()
            notify { it.onError(RecitationError.PLAYBACK_FAILED, surah, ayah) }
        }
    }

    /**
     * SPEC: الحارس على الملف الصوتي — ملف مدته اتغيّرت عن المدة اللي اتفحص عليها
     * (سجل `audio_overrides`) هو ملف تاني عند المصدر، فبيتشال بدل ما يتشغّل.
     */
    private fun durationIsWrong(code: String, surah: Int, actualMs: Long): Boolean {
        val verified = QuranAudio.overrideDurationMs(context, code, surah)
        if (!QuranAudio.durationOff(verified, actualMs)) return false
        QuranAudio.delete(context, code, surah)
        return true
    }

    /**
     * SPEC: listening — the wash changes in the same moment the sound moves.
     *
     * The player's own clock decides which verse is playing, read every [TICK_MS]: a timer alone
     * drifts the moment a seek lands late, the file buffers, or the speed changes. The segment
     * timer below still ends the verse, so the last verse of a surah is not left open.
     */
    private val positionTicker = object : Runnable {
        override fun run() {
            if (!playing) return
            syncToPosition()
            handler.postDelayed(this, TICK_MS)
        }
    }

    private fun startTicker() {
        handler.removeCallbacks(positionTicker)
        handler.postDelayed(positionTicker, TICK_MS)
    }

    private fun stopTicker() {
        handler.removeCallbacks(positionTicker)
    }

    /** Reads the player's own position and moves the playing verse to the one it falls in. */
    internal fun syncToPosition() {
        val p = player ?: return
        if (surah <= 0) return
        val position = try {
            p.currentPosition.toLong()
        } catch (e: IllegalStateException) {
            return
        }
        val cut = AyahTimeline.of(context, Prefs.quranReciter, surah)
        if (cut.isEmpty()) {
            // مفيش تايم لاين: مفيش تقدير. التظليل والرقم مايتحركوش غير من موضع حقيقي
            // في التوقيتات؛ التقدير من نسبة المدة كان بيجري أسرع من الصوت ويلخبط العرض.
            publish()
            return
        }
        val playingNow = cut.firstOrNull { position >= it.startMs && position < it.endMs } ?: return
        if (playingNow.ayah == sequence.ayah) return
        sequence.seek(playingNow.ayah)
        segment = playingNow
        perAyah = true
        publish()
    }

    /**
     * Stops the slice at the verse's end, so the next verse starts where this one ends.
     *
     * [fromMs] is the slice's own start, used when the player's clock cannot be trusted yet:
     * the seek that put the verse in place is still in flight, and a device that never calls
     * back on it would otherwise leave the verse-by-verse clock unarmed for the whole surah.
     */
    private fun scheduleSegmentEnd(fromMs: Long? = null) {
        stopSegmentClock()
        val cut = segment ?: return
        val p = player ?: return
        val position = fromMs ?: try {
            p.currentPosition.toLong()
        } catch (e: IllegalStateException) {
            cut.startMs
        }
        val remaining = (cut.endMs - position).coerceAtLeast(60L)
        val runnable = Runnable { segmentClockFired() }
        segmentEnd = runnable
        handler.postDelayed(runnable, (remaining / speed).toLong())
    }

    /**
     * The verse's slice reached its end: the clock's own edge, kept in one place so the timer
     * and the test that proves the wash follows the sound run the very same code.
     */
    internal fun segmentClockFired() {
        if (!playing) return
        playing = false
        onAyahComplete()
    }

    private fun stopSegmentClock() {
        segmentEnd?.let { handler.removeCallbacks(it) }
        segmentEnd = null
    }

    private fun applySpeed(mp: MediaPlayer) {
        try {
            mp.playbackParams = PlaybackParams().setSpeed(speed).setPitch(1f)
        } catch (e: Exception) {
            // Some devices refuse the parameter set; the ayah still plays at 1x.
        }
    }

    private fun onAyahComplete() {
        stopSegmentClock()
        if (sequence.ayah >= to) stopTicker()
        val finished = sequence.ayah
        playing = false
        // SPEC: without a cut, the whole file is one verse. Repeating it per ayah would play the
        // surah 286 times over, so the file ends the passage instead.
        if (!perAyah) {
            // قرار محمد (٢٩ ديسمبر): المشغّل ما يقفش عند آخر السورة — يكمّل للي بعدها.
            continueOrFinish()
            return
        }
        // A verse counts as heard only when its own slice reached its end.
        if (surah > 0) ListeningProgress.mark(context, Prefs.quranReciter, surah, finished)
        notify { it.onAyahFinished(surah, finished) }
        if (waitForGap) {
            waitingForGap = true
            publish()
            return
        }
        if (sequence.next()) startCurrent() else continueOrFinish()
    }

    /**
     * قرار محمد (٢٩ ديسمبر): التلاوة تكمّل لوحدها للسورة اللي بعدها (ومفيش وقفة عند آخر
     * الجزء أو الربع)، والانتقال بيظهر لأن الـstate بيحمل السورة والآية الجديدة.
     * آخر سورة في المصحف (الناس ١١٤) = وقفة نظيفة، مفيش رجوع للأول.
     */
    private fun continueOrFinish() {
        if (surah in 1 until QuranMeta.SURAH_COUNT) {
            val next = surah + 1
            val total = QuranMeta.ayahCounts[next - 1]
            if (total > 0) {
                play(next, 1, total)
                return
            }
        }
        finishRange()
    }

    private fun finishRange() {
        release()
        waitingForGap = false
        playing = false
        publish()
        abandonFocus()
        RecitationService.stop(context)
        notify { it.onRangeFinished() }
    }

    private fun release() {
        stopTicker()
        stopSegmentClock()
        segment = null
        prepared = false
        val p = player ?: return
        player = null
        try {
            p.setOnCompletionListener(null)
            p.setOnErrorListener(null)
            p.setOnSeekCompleteListener(null)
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
            speed = speed,
            perAyah = perAyah,
            timed = segment != null,
            loaded = player != null
        )
        state = next
        // SPEC: "carry on from here" is the verse that was actually being played, so it is
        // written only while the recitation is running, never by moving the reader around.
        if ((playing || waitingForGap) && surah > 0 && sequence.ayah > 0) {
            if (surah != savedSurah || sequence.ayah != savedAyah) {
                savedSurah = surah
                savedAyah = sequence.ayah
                ListeningProgress.setStop(context, Prefs.quranReciter, surah, sequence.ayah)
            }
        }
        notify { it.onState(next) }
    }

    private inline fun notify(crossinline block: (RecitationController.Listener) -> Unit) {
        if (listeners.isEmpty()) return
        val snapshot = ArrayList(listeners)
        val run = Runnable { for (l in snapshot) block(l) }
        if (Looper.myLooper() == Looper.getMainLooper()) run.run() else handler.post(run)
    }
}
