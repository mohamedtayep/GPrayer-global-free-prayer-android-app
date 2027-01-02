package com.gprayer.app.ui

import android.content.Intent
import android.media.AudioAttributes
import android.media.MediaPlayer
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.view.Gravity
import android.view.View
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import com.gprayer.app.R
import com.gprayer.app.core.AyahTimeline
import com.gprayer.app.core.Fonts
import com.gprayer.app.core.HifzDigits
import com.gprayer.app.core.Palette
import com.gprayer.app.core.Prefs
import com.gprayer.app.core.QuranAudio
import com.gprayer.app.core.QuranMeta
import com.gprayer.app.core.QuranRepository
import com.gprayer.app.core.Talqeen

/**
 * «التلقين» — شاشة لوحدها في قسم القرآن بالمكتبة.
 *
 * بتسمّعك المقطع بصوت القارئ اللي تختاره، وتقف بعده سكوت ١٫٢٥× مدته عشان تردّده، وبعدين
 * اللي بعده، آية آية لحد آخر المدى. الآية الطويلة بتتقسم مقاطع قصيرة عند الوقف أو كل ٨
 * كلمات (الشغل ده كله في [Talqeen])، ومدة كل مقطع بتتوزّع من مدة الآية بنسبة حروفه.
 *
 * كل حاجة من الملفات اللي على الجهاز، بنفس توقيتات الآيات اللي التطبيق شايلها — مفيش
 * تسجيل جديد ولا مسار تنزيل جديد.
 *
 * SPEC (محمد، ٢ يناير): التلقين كرت لوحده، أربع أزرار: رجوع · تقدّم · إيقاف/تشغيل · تكرار،
 * و«التالي» يعدّي الآية.
 */
class TalqeenActivity : BaseActivity(), BottomNav.Tabbed {

    override val showsBackArrow: Boolean = true
    override val tab = BottomNav.LIBRARY

    companion object {
        const val EXTRA_SURAH = "talqeen_surah"
        const val EXTRA_FROM = "talqeen_from"
        const val EXTRA_TO = "talqeen_to"
    }

    private enum class Phase { IDLE, PLAYING, SILENCE, PAUSED, FINISHED }

    private lateinit var palette: Palette
    private lateinit var container: LinearLayout
    private lateinit var ayahView: TextView
    private lateinit var statusView: TextView
    private lateinit var counterView: TextView
    private lateinit var playButton: TextView

    private val handler = Handler(Looper.getMainLooper())
    private var player: MediaPlayer? = null

    private var surah = 1
    private var from = 1
    private var to = 1
    private var ayah = 1
    private var reciter = QuranAudio.DEFAULT

    private var chunks: List<Talqeen.Chunk> = emptyList()
    private var chunkIndex = 0

    /** تنزيل صوت القارئ من جوه الشاشة نفسها: سورة واحدة عند الحاجة، أو المصحف كله. */
    private var downloading = false
    private var downloadThread: Thread? = null
    private var downloadLabel: String = ""

    private var phase = Phase.IDLE
    /** كم باقي من المقطع الحالي أو من السكوت، لو الشاشة واقفة في نصه. */
    private var remainingMs = 0L

    /** الشاشة وقفت في نص السكوت (مش في نص الصوت) — الرجوع بيكمّل السكوت الأول. */
    private var pausedInSilence = false

    private val tick = Runnable { finishStep() }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        palette = Palette.of(this)
        applyPaletteToStatusBar()

        surah = intent.getIntExtra(EXTRA_SURAH, Prefs.talqeenSurah).coerceIn(1, QuranMeta.SURAH_COUNT)
        val total = QuranMeta.ayahCounts[surah - 1]
        from = intent.getIntExtra(EXTRA_FROM, Prefs.talqeenFrom).coerceIn(1, total)
        to = intent.getIntExtra(EXTRA_TO, Prefs.talqeenTo).coerceIn(from, total)
        ayah = from
        reciter = Prefs.talqeenReciter

        val scroll = ScrollView(this).apply { isVerticalScrollBarEnabled = false }
        container = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(20f), dp(8f), dp(20f), dp(28f))
        }
        scroll.addView(container)
        setContentView(scroll)
        build()
        loadAyah(ayah, play = false)
    }

    // ---- drawing ------------------------------------------------------------

    private fun build() {
        container.removeAllViews()
        container.addView(heading(getString(R.string.talqeen_title), 26f))
        container.addView(sub(getString(R.string.talqeen_intro)))

        val card = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            background = Ui.rounded(this@TalqeenActivity, palette.card, 16f, palette.stroke)
            setPadding(dp(16f), dp(16f), dp(16f), dp(16f))
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply { topMargin = dp(12f) }
        }
        counterView = TextView(this).apply {
            textSize = 12f
            typeface = Fonts.regular(this@TalqeenActivity)
            setTextColor(palette.muted)
            gravity = Gravity.START
        }
        ayahView = TextView(this).apply {
            textSize = 24f
            typeface = Fonts.mushaf(this@TalqeenActivity)
            setTextColor(palette.text)
            gravity = Gravity.CENTER
            setLineSpacing(dp(10f).toFloat(), 1f)
            setPadding(0, dp(10f), 0, dp(10f))
        }
        statusView = TextView(this).apply {
            textSize = 13f
            typeface = Fonts.regular(this@TalqeenActivity)
            setTextColor(palette.muted)
            gravity = Gravity.CENTER
        }
        card.addView(counterView)
        card.addView(ayahView)
        card.addView(statusView)
        container.addView(card)

        container.addView(sectionLabel(getString(R.string.talqeen_range)))
        container.addView(row(
            ghost(rangeLabel(surah, from, to)) { pickSurah() },
            ghost(reciterLabel()) { pickReciter() }
        ))
        container.addView(row(
            ghost(ayahLabel(from, true)) { pickAyah(true) },
            ghost(ayahLabel(to, false)) { pickAyah(false) }
        ))

        container.addView(row(
            ghost(
                if (downloading) getString(R.string.talqeen_download_stop)
                else getString(R.string.talqeen_download_all_row)
            ) { downloadWholeMushaf() }
        ))

        container.addView(sectionLabel(getString(R.string.talqeen_controls)))
        playButton = ghost("") { togglePlay() }
        container.addView(row(
            ghost(getString(R.string.talqeen_back)) { stepBack() },
            ghost(getString(R.string.talqeen_forward)) { stepForward() },
            playButton
        ))
        container.addView(row(
            ghost(getString(R.string.talqeen_repeat)) { repeatChunk() },
            ghost(getString(R.string.talqeen_next_ayah)) { nextAyah() }
        ))
        refresh()
    }

    private fun heading(text: String, size: Float): TextView = TextView(this).apply {
        this.text = text
        textSize = size
        typeface = Fonts.display(this@TalqeenActivity)
        setTextColor(palette.text)
        gravity = Gravity.CENTER
        setPadding(0, dp(8f), 0, 0)
    }

    private fun sub(text: String): TextView = TextView(this).apply {
        this.text = text
        textSize = 13f
        typeface = Fonts.regular(this@TalqeenActivity)
        setTextColor(palette.muted)
        gravity = Gravity.CENTER
        setPadding(dp(4f), dp(6f), dp(4f), dp(2f))
    }

    private fun sectionLabel(text: String): TextView = TextView(this).apply {
        this.text = text
        textSize = 12f
        typeface = Fonts.bold(this@TalqeenActivity)
        setTextColor(palette.muted)
        setPadding(dp(4f), dp(16f), 0, dp(6f))
    }

    private fun row(vararg views: View): LinearLayout {
        val line = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            )
        }
        for (view in views) {
            val params = LinearLayout.LayoutParams(0, dp(46f), 1f)
            params.marginEnd = dp(6f)
            line.addView(view, params)
        }
        return line
    }

    private fun ghost(label: String, onClick: () -> Unit): TextView = TextView(this).apply {
        text = label
        textSize = 14f
        gravity = Gravity.CENTER
        maxLines = 2
        typeface = Fonts.regular(this@TalqeenActivity)
        setTextColor(palette.text)
        background = Ui.rounded(this@TalqeenActivity, palette.bg, 12f, palette.stroke)
        setOnClickListener { onClick() }
    }

    private fun rangeLabel(surah: Int, from: Int, to: Int): String =
        getString(R.string.talqeen_surah_row, QuranMeta.name(surah), HifzDigits.of(from), HifzDigits.of(to))

    private fun reciterLabel(): String {
        val found = QuranAudio.reciter(this, reciter)
        return getString(R.string.talqeen_reciter_row, QuranAudio.displayName(this, found))
    }

    private fun ayahLabel(value: Int, isFrom: Boolean): String = getString(
        if (isFrom) R.string.talqeen_from_row else R.string.talqeen_to_row,
        HifzDigits.of(value)
    )

    private fun refresh() {
        val chunk = chunks.getOrNull(chunkIndex)
        ayahView.text = chunk?.text ?: ""
        counterView.text = getString(
            R.string.talqeen_counter,
            QuranMeta.name(surah),
            HifzDigits.of(ayah),
            HifzDigits.of(chunkIndex + 1),
            HifzDigits.of(chunks.size.coerceAtLeast(1))
        )
        playButton.text = if (phase == Phase.PLAYING || phase == Phase.SILENCE) {
            getString(R.string.talqeen_pause)
        } else {
            getString(R.string.talqeen_play)
        }
        statusView.text = when {
            downloading -> downloadLabel
            else -> when (phase) {
            Phase.PLAYING -> getString(R.string.talqeen_state_playing)
            Phase.SILENCE -> getString(
                R.string.talqeen_state_silence,
                HifzDigits.of(((chunk?.let { Talqeen.silenceMs(it.lengthMs) } ?: 0L) / 1000L).toInt())
            )
            Phase.PAUSED -> getString(R.string.talqeen_state_paused)
            Phase.FINISHED -> getString(R.string.talqeen_state_done)
            Phase.IDLE -> getString(R.string.talqeen_state_idle)
            }
        }
    }

    // ---- the range ----------------------------------------------------------

    private fun pickSurah() {
        stop()
        val names = (1..QuranMeta.SURAH_COUNT).map { i ->
            "${HifzDigits.of(i)} · ${QuranMeta.name(i)}"
        }.toTypedArray()
        androidx.appcompat.app.AlertDialog.Builder(this)
            .setTitle(R.string.talqeen_surah_pick)
            .setItems(names) { _, which ->
                surah = which + 1
                val total = QuranMeta.ayahCounts[surah - 1]
                from = 1
                to = minOf(total, 7)
                ayah = from
                save()
                build()
                loadAyah(ayah, play = false)
            }
            .show()
    }

    private fun pickAyah(isFrom: Boolean) {
        stop()
        val total = QuranMeta.ayahCounts[surah - 1]
        val numbers = (1..total).map { "${HifzDigits.of(it)} — ${shortAyah(it)}" }.toTypedArray()
        androidx.appcompat.app.AlertDialog.Builder(this)
            .setTitle(if (isFrom) R.string.talqeen_from_pick else R.string.talqeen_to_pick)
            .setItems(numbers) { _, which ->
                val value = which + 1
                if (isFrom) {
                    from = value
                    if (to < from) to = from
                } else {
                    to = value
                    if (from > to) from = to
                }
                ayah = from
                save()
                build()
                loadAyah(ayah, play = false)
            }
            .show()
    }

    private fun shortAyah(number: Int): String {
        val text = display(surah, number)
        return if (text.length > 40) text.take(40).trimEnd() + "…" else text
    }

    private fun pickReciter() {
        stop()
        val list = QuranAudio.reciters(this)
        val labels = list.map { item ->
            val name = QuranAudio.displayName(this, item)
            if (QuranAudio.isDownloaded(this, item.code, surah)) name
            else getString(R.string.talqeen_reciter_needs_download, name)
        }.toTypedArray()
        val index = list.indexOfFirst { it.code == reciter }
        androidx.appcompat.app.AlertDialog.Builder(this)
            .setTitle(R.string.talqeen_reciter_pick)
            .setSingleChoiceItems(labels, index) { dialog, which ->
                val chosen = list[which]
                dialog.dismiss()
                reciter = chosen.code
                Prefs.talqeenReciter = reciter
                build()
                loadAyah(ayah, play = false)
            }
            .setNegativeButton(R.string.talqeen_cancel, null)
            .show()
    }

    /**
     * السورة مش على الجهاز مع القارئ ده: ننزّلها هنا، ولو المستخدم قال أيوه نبدأ نسمّع
     * أول ما تخلص — التشغيل بيبدأ فورًا، مفيش رسالة «نزّل المصحف».
     */
    private fun offerSurahDownload(autoPlay: Boolean) {
        val name = QuranAudio.displayName(this, QuranAudio.reciter(this, reciter))
        androidx.appcompat.app.AlertDialog.Builder(this)
            .setTitle(R.string.talqeen_download_surah_title)
            .setMessage(getString(R.string.talqeen_download_surah_body, QuranMeta.name(surah), name))
            .setPositiveButton(R.string.talqeen_download_now) { _, _ -> downloadSurah(autoPlay) }
            .setNegativeButton(R.string.talqeen_cancel, null)
            .show()
    }

    private fun downloadSurah(autoPlay: Boolean) {
        if (downloading) return
        downloading = true
        downloadLabel = getString(R.string.talqeen_downloading_surah, QuranMeta.name(surah))
        refresh()
        val target = surah
        val code = reciter
        downloadThread = Thread {
            val ok = runCatching { com.gprayer.app.core.AudioLibrary.downloadSurah(this, code, target) }
                .getOrDefault(false)
            runOnUiThread {
                downloading = false
                downloadLabel = ""
                if (ok) {
                    build()
                    loadAyah(ayah, play = autoPlay)
                    if (autoPlay && chunks.isNotEmpty()) startChunk(0)
                } else {
                    refresh()
                    toast(getString(R.string.talqeen_download_failed))
                }
            }
        }.also { it.name = "talqeen-download"; it.isDaemon = true; it.start() }
    }

    /** تنزيل مصحف القارئ كامل من جوه «التلقين» — عشان التشغيل مايتوقفش على سورة ناقصة. */
    private fun downloadWholeMushaf() {
        if (downloading) {
            com.gprayer.app.core.AudioLibrary.cancel()
            return
        }
        val name = QuranAudio.displayName(this, QuranAudio.reciter(this, reciter))
        androidx.appcompat.app.AlertDialog.Builder(this)
            .setTitle(R.string.talqeen_download_all_title)
            .setMessage(getString(R.string.talqeen_download_all_body, name))
            .setPositiveButton(R.string.talqeen_download_now) { _, _ ->
                downloading = true
                downloadLabel = getString(R.string.talqeen_downloading_all, name)
                build()
                val code = reciter
                downloadThread = Thread {
                    val summary = runCatching {
                        com.gprayer.app.core.AudioLibrary.downloadAll(this, code) { done, total ->
                            runOnUiThread {
                                downloadLabel = getString(
                                    R.string.talqeen_downloading_all_progress,
                                    HifzDigits.of(done),
                                    HifzDigits.of(total)
                                )
                                statusView.text = downloadLabel
                            }
                        }
                    }.getOrNull()
                    runOnUiThread {
                        downloading = false
                        downloadLabel = ""
                        build()
                        if (summary != null && summary.done < summary.total) {
                            toast(getString(R.string.talqeen_download_partial, HifzDigits.of(summary.done), HifzDigits.of(summary.total)))
                        }
                    }
                }.also { it.name = "talqeen-download-all"; it.isDaemon = true; it.start() }
            }
            .setNegativeButton(R.string.talqeen_cancel, null)
            .show()
    }

    // ---- playing ------------------------------------------------------------

    private fun display(surah: Int, ayah: Int): String {
        val raw = QuranRepository.ayah(this, surah, ayah)
        return QuranRepository.stripBasmala(this, surah, ayah, raw)
    }

    private fun loadAyah(number: Int, play: Boolean) {
        handler.removeCallbacks(tick)
        releasePlayer()
        ayah = number.coerceIn(from, to)
        chunks = emptyList()
        chunkIndex = 0
        remainingMs = 0L
        val segment = AyahTimeline.segment(this, reciter, surah, ayah)
        if (segment == null || segment.lengthMs <= 0L) {
            phase = Phase.IDLE
            ayahView.text = display(surah, ayah)
            counterView.text = getString(R.string.talqeen_counter, QuranMeta.name(surah), HifzDigits.of(ayah), HifzDigits.of(1), HifzDigits.of(1))
            statusView.text = getString(R.string.talqeen_no_timings)
            playButton.text = getString(R.string.talqeen_play)
            return
        }
        chunks = Talqeen.split(display(surah, ayah), segment.lengthMs)
            .map { Talqeen.Chunk(it.text, segment.startMs + it.startMs, segment.startMs + it.endMs) }
        phase = Phase.IDLE
        refresh()
        if (play) startChunk(0)
    }

    private fun startChunk(index: Int, offsetMs: Long = 0L) {
        if (index !in chunks.indices) {
            nextAyah()
            return
        }
        val chunk = chunks[index]
        chunkIndex = index
        val file = QuranAudio.surahFile(this, reciter, surah)
        if (!file.exists()) {
            phase = Phase.IDLE
            refresh()
            // مفيش ملف للسورة مع القارئ ده: بننزّلها من هنا ونكمّل التشغيل على طول،
            // بدل ما نقول للمستخدم «نزّل المصحف» ونسيبه (قرار محمد، ٢ يناير).
            offerSurahDownload(autoPlay = true)
            return
        }
        releasePlayer()
        val made = MediaPlayer()
        val ok = runCatching {
            made.setAudioAttributes(
                AudioAttributes.Builder()
                    .setUsage(AudioAttributes.USAGE_MEDIA)
                    .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
                    .build()
            )
            made.setDataSource(file.absolutePath)
            made.prepare()
            made.seekTo((chunk.startMs + offsetMs).coerceAtLeast(0L).toInt())
            made.start()
        }.isSuccess
        if (!ok) {
            runCatching { made.release() }
            phase = Phase.IDLE
            refresh()
            toast(getString(R.string.talqeen_unavailable))
            return
        }
        player = made
        val left = (chunk.lengthMs - offsetMs).coerceAtLeast(200L)
        phase = Phase.PLAYING
        remainingMs = left
        handler.postDelayed(tick, left)
        refresh()
    }

    private fun finishStep() {
        when (phase) {
            Phase.PLAYING -> {
                releasePlayer()
                val chunk = chunks.getOrNull(chunkIndex) ?: return nextAyah()
                val silence = Talqeen.silenceMs(chunk.lengthMs)
                phase = Phase.SILENCE
                remainingMs = silence
                handler.postDelayed(tick, silence)
                refresh()
            }
            Phase.SILENCE -> {
                if (chunkIndex + 1 < chunks.size) startChunk(chunkIndex + 1) else nextAyah()
            }
            else -> Unit
        }
    }

    private fun togglePlay() {
        when (phase) {
            Phase.PLAYING, Phase.SILENCE -> pauseNow()
            Phase.PAUSED -> resumeNow()
            else -> {
                if (chunks.isEmpty()) loadAyah(ayah, play = false)
                if (chunks.isEmpty()) {
                    toast(getString(R.string.talqeen_no_timings))
                } else {
                    startChunk(chunkIndex)
                }
            }
        }
    }

    private fun pauseNow() {
        handler.removeCallbacks(tick)
        pausedInSilence = phase == Phase.SILENCE
        if (phase == Phase.PLAYING) {
            val chunk = chunks.getOrNull(chunkIndex)
            val played = runCatching {
                (player?.currentPosition?.toLong() ?: 0L) - (chunk?.startMs ?: 0L)
            }.getOrDefault(0L)
            remainingMs = (chunk?.lengthMs ?: 0L) - played.coerceAtLeast(0L)
            releasePlayer()
        }
        phase = Phase.PAUSED
        refresh()
    }

    private fun resumeNow() {
        if (phase != Phase.PAUSED) return
        val chunk = chunks.getOrNull(chunkIndex)
        if (chunk == null || remainingMs <= 0L) {
            startChunk(chunkIndex)
            return
        }
        // نكمل من نفس النقطة: الباقي من السكوت، أو الباقي من الصوت.
        if (pausedInSilence) {
            phase = Phase.SILENCE
            handler.postDelayed(tick, remainingMs)
            refresh()
        } else {
            startChunk(chunkIndex, offsetMs = (chunk.lengthMs - remainingMs).coerceAtLeast(0L))
        }
    }

    private fun repeatChunk() {
        handler.removeCallbacks(tick)
        if (chunks.isEmpty()) {
            togglePlay()
            return
        }
        startChunk(chunkIndex)
    }

    private fun stepBack() {
        handler.removeCallbacks(tick)
        if (chunkIndex > 0) {
            startChunk(chunkIndex - 1)
            return
        }
        if (ayah > from) {
            loadAyah(ayah - 1, play = false)
            if (chunks.isNotEmpty()) startChunk(chunks.lastIndex)
        } else {
            startChunk(0)
        }
    }

    private fun stepForward() {
        handler.removeCallbacks(tick)
        if (chunkIndex + 1 < chunks.size) {
            startChunk(chunkIndex + 1)
        } else {
            nextAyah()
        }
    }

    private fun nextAyah() {
        handler.removeCallbacks(tick)
        releasePlayer()
        if (ayah < to) {
            loadAyah(ayah + 1, play = true)
            return
        }
        phase = Phase.FINISHED
        refresh()
        toast(getString(R.string.hifz_talqeen_done))
    }

    private fun stop() {
        handler.removeCallbacks(tick)
        releasePlayer()
        if (phase == Phase.PLAYING || phase == Phase.SILENCE) phase = Phase.IDLE
    }

    private fun releasePlayer() {
        val made = player
        player = null
        if (made != null) {
            runCatching { if (made.isPlaying) made.stop() }
            runCatching { made.release() }
        }
    }

    private fun save() {
        Prefs.talqeenSurah = surah
        Prefs.talqeenFrom = from
        Prefs.talqeenTo = to
    }

    override fun onStop() {
        super.onStop()
        stop()
        refresh()
    }

    override fun onDestroy() {
        handler.removeCallbacksAndMessages(null)
        releasePlayer()
        super.onDestroy()
    }

    private fun dp(value: Float): Int = (value * resources.displayMetrics.density).toInt()

    private fun toast(text: String) {
        android.widget.Toast.makeText(this, text, android.widget.Toast.LENGTH_SHORT).show()
    }
}
