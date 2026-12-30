package com.gprayer.app.ui

import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Path
import android.util.AttributeSet
import android.view.Gravity
import android.view.View
import android.widget.LinearLayout
import android.widget.TextView
import com.gprayer.app.R
import com.gprayer.app.core.Fonts
import com.gprayer.app.core.HifzDigits
import com.gprayer.app.core.ListeningProgress
import com.gprayer.app.core.Palette
import com.gprayer.app.core.Prefs
import com.gprayer.app.core.QuranMeta
import com.gprayer.app.core.RecitationController
import com.gprayer.app.core.RecitationError
import com.gprayer.app.core.RecitationState

/**
 * The recitation bar: play or pause, the speed, how much of the surah is played, how many
 * times the passage and the ayah repeat, "wait for the gap", and where the listener got to.
 *
 * It owns no player. Everything it does goes through [RecitationController], so the bar,
 * the reader and the memorisation screen all hear the same state from one place.
 *
 * The host screen does two things: put this view under the page, and call [setVerse]
 * whenever the reader moves, so the bar knows which ayah is on screen.
 *
 * SPEC: listening tab - the recitation bar, ayah by ayah selection, carry on from where the
 * listener stopped.
 */
class RecitationBarView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null
) : LinearLayout(context, attrs) {

    private companion object {
        /** The repeat counts the bar cycles through, in order. */
        val REPEATS = intArrayOf(1, 2, 3, 5, 10)
    }

    private val palette = Palette.of(context)
    private var controller: RecitationController? = null

    private var surah = 1
    private var from = 1
    private var to = 1
    private var speed = 1f
    private var repeatRange = 1
    private var repeatAyah = 1
    private var waitForGap = false
    private var perAyah = true
    private var mode = ListeningProgress.Mode.SINGLE

    private val playButton = PlayPauseView(context)
    private val nowLabel = label("", 14f, palette.muted)
    private val speedPill = chip(14f)
    private val speedsRow = LinearLayout(context)
    private val modeRow = LinearLayout(context)
    private val singleChip = chip(12.5f)
    private val toEndChip = chip(12.5f)
    private val rangeChip = chip(12.5f)
    private val rangeLabel = label("", 13f, palette.muted).apply { textDirection = TEXT_DIRECTION_LTR }
    private val editChip = chip(12.5f)
    private val repeatRangeChip = chip(12.5f)
    private val repeatAyahChip = chip(12.5f)
    private val waitChip = chip(12.5f)
    private val resumeChip = chip(13f)
    private val progressLabel = label("", 12.5f, palette.muted)

    /** شريط التقدم: بيتسحب بالآية — المشغّل هنا آية بآية، فالسحب بيختار آية مش ميلي ثانية. */
    private val seekBar = android.widget.SeekBar(context)
    private var seeking = false
    private var dragAyah = 0

    private val listener = object : RecitationController.Listener {
        override fun onState(state: RecitationState) = render(state)

        override fun onRangeFinished() {
            playButton.playing = false
            paintProgress()
        }

        override fun onAyahFinished(surah: Int, ayah: Int) {
            paintProgress()
        }

        override fun onError(error: RecitationError, surah: Int, ayah: Int) {
            if (error == RecitationError.NOT_DOWNLOADED) {
                nowLabel.text = context.getString(R.string.rec_not_downloaded)
            }
        }
    }

    init {
        orientation = VERTICAL
        // The bar follows the interface language: Arabic reads right to left, so the
        // play disc sits on the right of the row, not the left.
        layoutDirection = if (isArabic()) LAYOUT_DIRECTION_RTL else LAYOUT_DIRECTION_LTR
        setPadding(0, dp(12f), 0, dp(6f))
        mode = ListeningProgress.mode(context)
        buildRows()
        paint()
    }

    /** Called once by the host screen with the app's single controller. */
    fun bind(recitation: RecitationController) {
        controller?.removeListener(listener)
        controller = recitation
        recitation.addListener(listener)
        render(recitation.state)
    }

    /**
     * The reader tells the bar which ayah the page is on. What happens to the passage then
     * depends on the mode: one ayah follows the page, "to the end of the surah" starts where
     * the page is, and a passage picked by hand is kept as it is until the page leaves it.
     */
    fun setVerse(surah: Int, ayah: Int) {
        val safeSurah = surah.coerceIn(1, QuranMeta.SURAH_COUNT)
        val total = QuranMeta.ayahCounts[safeSurah - 1]
        val safeAyah = ayah.coerceIn(1, total)
        val playing = controller?.state?.let { !it.idle } == true
        // «الوقوف المؤقت مش اختيار جديد»: المشغّل لما يكون واقف على آية (paused) لسه شايل
        // المقطع الصح، فإعادة ضبطه على أول آية في الصفحة كانت بترجّع العنوان لآية تانية.
        // إعادة الضبط بتحصل بس لما المشغّل فاضي (idle) — يعني لا يوجد حاجة متحمّلة أصلاً.
        val idle = controller?.state?.loaded != true
        if (safeSurah != this.surah) {
            this.surah = safeSurah
            applyMode(safeAyah)
        } else if (idle) {
            when (mode) {
                ListeningProgress.Mode.SINGLE -> if (safeAyah != from) applyMode(safeAyah)
                ListeningProgress.Mode.TO_END -> if (safeAyah != from) applyMode(safeAyah)
                ListeningProgress.Mode.RANGE -> if (safeAyah < from || safeAyah > to) applyMode(safeAyah)
            }
        }
        // Only the running player needs its range kept in step; a bar that is merely being
        // pointed at a verse prepares nothing, so it never starts a selection by itself.
        if (playing) controller?.select(this.surah, from, to)
        render(controller?.state ?: RecitationState())
    }

    /** The passage the bar is set to, for the host to highlight on the page. */
    /** The surah and the verse the bar's current mode ends at — what the player will reach. */
    fun selection(): Pair<Int, Int> = surah to to

    fun release() {
        controller?.removeListener(listener)
        controller = null
    }

    // ---- building ---------------------------------------------------------

    private fun buildRows() {
        val row1 = LinearLayout(context).apply {
            orientation = HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        playButton.layoutParams = LayoutParams(dp(44f), dp(44f)).apply { marginEnd = dp(12f) }
        playButton.contentDescription = context.getString(
            if (controller?.state?.playing == true) R.string.rec_pause_desc else R.string.rec_play_desc
        )
        playButton.isFocusable = true
        playButton.importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_YES
        playButton.setOnClickListener { togglePlay() }
        row1.addView(playButton)
        row1.addView(nowLabel)
        speedPill.layoutParams = LayoutParams(LayoutParams.WRAP_CONTENT, LayoutParams.WRAP_CONTENT).apply {
            marginStart = dp(12f)
        }
        row1.addView(speedPill)
        addView(row1)

        seekBar.max = 1000
        seekBar.progress = 0
        seekBar.layoutParams = LayoutParams(LayoutParams.MATCH_PARENT, dp(24f)).apply {
            topMargin = dp(8f)
        }
        seekBar.setOnSeekBarChangeListener(object : android.widget.SeekBar.OnSeekBarChangeListener {
            override fun onStartTrackingTouch(sb: android.widget.SeekBar) {
                seeking = true
            }

            override fun onProgressChanged(sb: android.widget.SeekBar, progress: Int, fromUser: Boolean) {
                if (!fromUser) return
                dragAyah = ayahAt(progress)
                // الاسم بيتغيّر مع الصبع: المستخدم شايف الآية اللي هيروح لها قبل ما يسيب
                nowLabel.text = context.getString(R.string.rec_now, HifzDigits.of(dragAyah))
            }

            override fun onStopTrackingTouch(sb: android.widget.SeekBar) {
                val c = controller
                val first = from.coerceAtLeast(1)
                val last = to.coerceAtLeast(first)
                val target = ayahAt(sb.progress).coerceIn(first, last)
                dragAyah = target
                if (c != null) {
                    val wasPlaying = c.state.playing
                    // آية تانية = مقطع جديد من نفس السورة، والعنوان يتبعها
                    c.jumpTo(target)
                    if (wasPlaying) c.resume()
                    render(c.state)
                }
                nowLabel.text = context.getString(R.string.rec_now, HifzDigits.of(target))
                seeking = false
            }
        })
        addView(seekBar)

        speedsRow.orientation = HORIZONTAL
        speedsRow.layoutParams = LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT).apply {
            topMargin = dp(12f)
        }
        for (value in RecitationController.SPEEDS) {
            val option = chip(13f)
            option.textDirection = TEXT_DIRECTION_LTR
            option.text = speedText(value)
            option.gravity = Gravity.CENTER
            option.layoutParams = LayoutParams(0, LayoutParams.WRAP_CONTENT, 1f).apply { marginEnd = dp(8f) }
            option.setPadding(0, dp(7f), 0, dp(7f))
            option.setOnClickListener {
                speed = value
                controller?.setSpeed(value)
                paint()
            }
            speedsRow.addView(option)
        }
        addView(speedsRow)

        // How much of the surah plays: one ayah, the rest of the surah, or a passage.
        modeRow.orientation = HORIZONTAL
        modeRow.gravity = Gravity.CENTER_VERTICAL
        modeRow.layoutParams = LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT).apply {
            topMargin = dp(10f)
        }
        singleChip.text = context.getString(R.string.listen_mode_single)
        toEndChip.text = context.getString(R.string.listen_mode_to_end)
        rangeChip.text = context.getString(R.string.listen_mode_range)
        editChip.text = context.getString(R.string.rec_edit)
        singleChip.setOnClickListener { chooseMode(ListeningProgress.Mode.SINGLE) }
        toEndChip.setOnClickListener { chooseMode(ListeningProgress.Mode.TO_END) }
        rangeChip.setOnClickListener { chooseMode(ListeningProgress.Mode.RANGE) }
        editChip.setOnClickListener { pickRange() }
        for (pill in arrayOf(singleChip, toEndChip, rangeChip)) {
            pill.layoutParams = LayoutParams(LayoutParams.WRAP_CONTENT, LayoutParams.WRAP_CONTENT).apply {
                marginEnd = dp(8f)
            }
            modeRow.addView(pill)
        }
        rangeLabel.layoutParams = LayoutParams(LayoutParams.WRAP_CONTENT, LayoutParams.WRAP_CONTENT).apply {
            marginEnd = dp(8f)
        }
        modeRow.addView(rangeLabel)
        editChip.layoutParams = LayoutParams(LayoutParams.WRAP_CONTENT, LayoutParams.WRAP_CONTENT)
        modeRow.addView(editChip)
        addView(modeRow)

        val toggles = LinearLayout(context).apply {
            orientation = HORIZONTAL
            layoutParams = LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT).apply {
                topMargin = dp(10f)
            }
        }
        repeatRangeChip.setOnClickListener {
            repeatRange = nextRepeat(repeatRange)
            controller?.setRepeatRange(repeatRange)
            paint()
        }
        repeatAyahChip.setOnClickListener {
            repeatAyah = nextRepeat(repeatAyah)
            controller?.setRepeatAyah(repeatAyah)
            paint()
        }
        waitChip.setOnClickListener {
            waitForGap = !waitForGap
            controller?.setWaitForGap(waitForGap)
            paint()
        }
        for (pill in arrayOf(repeatRangeChip, repeatAyahChip, waitChip)) {
            pill.layoutParams = LayoutParams(LayoutParams.WRAP_CONTENT, LayoutParams.WRAP_CONTENT).apply {
                marginEnd = dp(8f)
            }
            toggles.addView(pill)
        }
        addView(toggles)

        // "Carry on from here": the verse the listener stopped at, offered as one tap.
        resumeChip.layoutParams = LayoutParams(LayoutParams.WRAP_CONTENT, LayoutParams.WRAP_CONTENT).apply {
            topMargin = dp(12f)
        }
        resumeChip.setOnClickListener { resumeFromStop() }
        addView(resumeChip)

        progressLabel.layoutParams = LayoutParams(LayoutParams.WRAP_CONTENT, LayoutParams.WRAP_CONTENT).apply {
            topMargin = dp(8f)
        }
        addView(progressLabel)
    }

    private fun paint() {
        speedPill.textDirection = TEXT_DIRECTION_LTR
        speedPill.text = speedText(speed)
        repeatRangeChip.text = context.getString(R.string.rec_repeat_range, HifzDigits.of(repeatRange))
        repeatAyahChip.text = context.getString(R.string.rec_repeat_ayah, HifzDigits.of(repeatAyah))
        waitChip.text = context.getString(R.string.rec_wait_gap)
        rangeLabel.text = context.getString(R.string.rec_range_value, HifzDigits.of(from), HifzDigits.of(to))
        style(repeatRangeChip, repeatRange > 1)
        style(repeatAyahChip, repeatAyah > 1)
        style(waitChip, waitForGap)
        style(speedPill, true)
        style(singleChip, mode == ListeningProgress.Mode.SINGLE)
        style(toEndChip, mode == ListeningProgress.Mode.TO_END)
        style(rangeChip, mode == ListeningProgress.Mode.RANGE)
        style(editChip, true)
        val showRange = mode == ListeningProgress.Mode.RANGE
        rangeLabel.visibility = if (showRange) View.VISIBLE else View.GONE
        editChip.visibility = if (showRange) View.VISIBLE else View.GONE
        for (i in 0 until speedsRow.childCount) {
            val option = speedsRow.getChildAt(i) as TextView
            style(option, RecitationController.SPEEDS[i] == speed)
        }
        paintResume()
        paintProgress()
        invalidate()
    }

    /** The stop is offered only when there is one, and only for the reciter chosen now. */
    private fun paintResume() {
        val stop = ListeningProgress.stop(context)
        val code = Prefs.quranReciter
        if (stop == null || stop.code != code) {
            resumeChip.visibility = View.GONE
            return
        }
        resumeChip.visibility = View.VISIBLE
        val name = QuranMeta.name(stop.surah.coerceIn(1, QuranMeta.SURAH_COUNT))
        resumeChip.text = context.getString(
            R.string.listen_resume_from,
            name,
            HifzDigits.of(stop.ayah)
        )
        style(resumeChip, true)
    }

    private fun paintProgress() {
        paintSeek()
        val total = QuranMeta.ayahCounts[surah.coerceIn(1, QuranMeta.SURAH_COUNT) - 1]
        val heard = ListeningProgress.count(context, Prefs.quranReciter, surah)
        // التحذير ده كان بيطلع لما الملف مش منزّل، مع إن التوقيتات موجودة والتشغيل بيبدأ
        // من الآية المختارة فعلاً. الصح: يطلع بس لما التوقيتات نفسها مش متاحة.
        progressLabel.text = if (controller?.state?.timed == true || perAyah) {
            context.getString(R.string.listen_progress, HifzDigits.of(heard), HifzDigits.of(total))
        } else {
            context.getString(R.string.listen_no_timings)
        }
    }

    /** الآية المقابلة لنسبة على الشريط، بين from وto. */
    private fun ayahAt(progress: Int): Int {
        val first = from.coerceAtLeast(1)
        val last = to.coerceAtLeast(first)
        if (last == first) return first
        val span = last - first
        return (first + Math.round(span * (progress / 1000f))).coerceIn(first, last)
    }

    /**
     * الشريط بيمشي بنفس اللي السحب بيقراه: رقم الآية جوه المقطع، مش زمن الملف.
     * (كان بيرسم بالزمن ويـseek بالفهرس، فالشريط يتحرك لآخر السورة والسحب يروح لآية تانية.)
     */
    private fun paintSeek() {
        val c0 = controller
        // في وضع الملف الكامل الشريط بيعرض التقدم بس ومش بيتسحب: السحب بيروح لآية
        // بالمؤشر والرسم بالوقت، فالاتنين مايتطابقوش — والشريط مايصحش يكدب.
        seekBar.isEnabled = c0?.state?.perAyah ?: false
        if (seeking) return
        val c = controller ?: return
        val state = c.state
        // وضع الملف الكامل (perAyah=false): الآية مش بتتقدّم رقم برقم، فالمؤشر لازم يتبع
        // **الوقت** وإلا يقف مكانه. وضع الآية-بآية بيفضل بالفهرس لأنه هو اللي بيتسحب بيه.
        if (!state.perAyah) {
            val duration = runCatching { c.durationMs() }.getOrDefault(0L)
            val position = runCatching { c.positionMs() }.getOrDefault(0L)
            seekBar.progress = if (duration <= 0L) 0
            else ((position * 1000L) / duration).toInt().coerceIn(0, 1000)
            return
        }
        val first = from.coerceAtLeast(1)
        val last = to.coerceAtLeast(first)
        if (last == first || state.ayah <= 0) {
            seekBar.progress = 0
            return
        }
        val done = (state.ayah - first).coerceIn(0, last - first)
        seekBar.progress = (done * 1000 / (last - first)).coerceIn(0, 1000)
    }

    private fun render(state: RecitationState) {
        if (state.surah > 0) {
            surah = state.surah
            from = state.fromAyah
            to = state.toAyah
            speed = state.speed
            repeatRange = state.rounds
            repeatAyah = state.ayahPlays
        }
        perAyah = state.perAyah
        playButton.playing = state.playing
        paintSeek()
        nowLabel.text = when {
            state.waitingForGap -> context.getString(R.string.rec_waiting)
            state.ayah > 0 -> context.getString(R.string.rec_now, HifzDigits.of(state.ayah))
            else -> context.getString(R.string.rec_play)
        }
        paint()
    }

    // ---- actions ----------------------------------------------------------

    private fun togglePlay() {
        // تشخيص مقصود: لو الضغطة واصلة، الرسالة دي لازم تظهر. لو مش ظهرت، اللمسة بتتسرق
        // قبل الزر (scrim/overlay)، والمشكلة مش في الصوت.
        android.widget.Toast.makeText(context, R.string.rec_press_seen, android.widget.Toast.LENGTH_SHORT).show()
        val c = controller ?: return
        // السورة مش على الجهاز؟ نشغّل من الشبكة وننزّلها في الخلفية للمرة القادمة.
        if (!com.gprayer.app.core.AudioLibrary.isReady(context, com.gprayer.app.core.Prefs.quranReciter, surah)) {
            val code = com.gprayer.app.core.Prefs.quranReciter
            val number = surah
            Thread {
                runCatching { com.gprayer.app.core.AudioLibrary.downloadSurah(context, code, number) }
            }.start()
        }
        val state = c.state
        when {
            state.playing -> c.pause()
            state.waitingForGap -> c.resume()
            state.idle && state.ayah > 0 && state.surah == surah -> c.resume()
            else -> c.play(surah, from, to)
        }
    }

    /** Picks how much plays, from the verse the reader is on now. */
    private fun chooseMode(chosen: ListeningProgress.Mode) {
        mode = chosen
        ListeningProgress.setMode(context, chosen)
        val anchor = controller?.state?.let { if (it.surah == surah && it.ayah > 0) it.ayah else from }
            ?: from
        applyMode(anchor)
        // A mode picked while the sound is running carries on from the verse being played.
        val state = controller?.state
        if (state != null && !state.idle) {
            controller?.play(surah, state.ayah.coerceIn(from, to), to)
        }
        paint()
    }

    /** Works out the passage for a mode, from the verse on screen. */
    private fun applyMode(anchorAyah: Int) {
        val total = QuranMeta.ayahCounts[surah.coerceIn(1, QuranMeta.SURAH_COUNT) - 1]
        val anchor = anchorAyah.coerceIn(1, total)
        when (mode) {
            ListeningProgress.Mode.SINGLE -> {
                from = anchor
                to = anchor
            }
            ListeningProgress.Mode.TO_END -> {
                from = anchor
                to = total
            }
            ListeningProgress.Mode.RANGE -> {
                if (anchor !in from..to) {
                    from = anchor
                    to = anchor
                }
            }
        }
    }

    private fun resumeFromStop() {
        val stop = ListeningProgress.stop(context) ?: return
        if (stop.code != Prefs.quranReciter) return
        val c = controller ?: return
        surah = stop.surah
        applyMode(stop.ayah)
        c.play(surah, from, to)
        paint()
    }

    private fun nextRepeat(current: Int): Int {
        val index = REPEATS.indexOf(current)
        return if (index < 0) REPEATS[0] else REPEATS[(index + 1) % REPEATS.size]
    }

    private fun speedText(value: Float): String = when (value) {
        1.25f -> com.gprayer.app.core.Digits.of("1.25") + "×"
        1.5f -> com.gprayer.app.core.Digits.of("1.5") + "×"
        1.75f -> com.gprayer.app.core.Digits.of("1.75") + "×"
        else -> com.gprayer.app.core.Digits.of("1") + "×"
    }

    /** The passage picker: two steppers, ayah to ayah, inside the surah the reader is on. */
    private fun pickRange() {
        val total = QuranMeta.ayahCounts[surah.coerceIn(1, QuranMeta.SURAH_COUNT) - 1]
        var start = from
        var end = to
        val box = LinearLayout(context).apply {
            orientation = VERTICAL
            setPadding(dp(20f), dp(12f), dp(20f), 0)
        }
        val fromRow = stepper(context.getString(R.string.rec_range_from), start) { delta ->
            start = (start + delta).coerceIn(1, end)
            box.getChildAt(0)?.let { (it as LinearLayout).getChildAt(2).let { n -> (n as TextView).text = HifzDigits.of(start) } }
        }
        val toRow = stepper(context.getString(R.string.rec_range_to), end) { delta ->
            end = (end + delta).coerceIn(start, total)
            box.getChildAt(1)?.let { (it as LinearLayout).getChildAt(2).let { n -> (n as TextView).text = HifzDigits.of(end) } }
        }
        box.addView(fromRow)
        box.addView(toRow)
        androidx.appcompat.app.AlertDialog.Builder(context)
            .setTitle(R.string.rec_range_pick)
            .setView(box)
            .setPositiveButton(R.string.rec_apply) { _, _ ->
                from = start
                to = end
                mode = ListeningProgress.Mode.RANGE
                ListeningProgress.setMode(context, mode)
                controller?.select(surah, from, to)
                paint()
            }
            .setNegativeButton(R.string.test_restart, null)
            .show()
    }

    /** A label with a number between two step buttons; the number sits at index 2. */
    private fun stepper(labelText: String, value: Int, onChange: (Int) -> Unit): LinearLayout {
        val row = LinearLayout(context).apply {
            orientation = HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            minimumHeight = dp(52f)
        }
        row.addView(label(labelText, 15f, palette.muted).apply {
            layoutParams = LayoutParams(0, LayoutParams.WRAP_CONTENT, 1f)
        })
        row.addView(step("\u2212") { onChange(-1) })
        row.addView(label(HifzDigits.of(value), 20f, palette.text).apply {
            typeface = Fonts.display(context)
            gravity = Gravity.CENTER
            width = dp(56f)
        })
        row.addView(step("+") { onChange(1) })
        return row
    }

    private fun step(labelText: String, onClick: () -> Unit): TextView =
        label(labelText, 17f, palette.gold).apply {
            gravity = Gravity.CENTER
            background = Ui.rounded(context, palette.bg, 8f, palette.stroke)
            layoutParams = LayoutParams(dp(32f), dp(32f))
            setOnClickListener { onClick() }
        }

    // ---- small pieces -----------------------------------------------------

    private fun isArabic(): Boolean =
        resources.configuration.locales[0].language.startsWith("ar")

    private fun dp(value: Float): Int = (value * resources.displayMetrics.density).toInt()

    private fun label(text: String, size: Float, color: Int): TextView = TextView(context).apply {
        this.text = text
        textSize = size
        typeface = Fonts.regular(context)
        setTextColor(color)
    }

    private fun chip(size: Float): TextView = TextView(context).apply {
        textSize = size
        typeface = Fonts.regular(context)
        setPadding(dp(12f), dp(6f), dp(12f), dp(6f))
    }

    private fun style(view: TextView, active: Boolean) {
        view.setTextColor(if (active) palette.gold else palette.muted)
        view.background = Ui.rounded(context, 0x00000000, 999f, if (active) palette.gold else palette.stroke)
    }

    /** The play/pause disc, drawn rather than shipped as an icon asset. */
    private class PlayPauseView(context: Context) : View(context) {

        var playing = false
            set(value) {
                field = value
                invalidate()
            }

        private val fill = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL }
        private val triangle = Path()

        override fun onDraw(canvas: Canvas) {
            val d = resources.displayMetrics.density
            val palette = Palette.of(context)
            fill.color = palette.gold
            canvas.drawCircle(width / 2f, height / 2f, width / 2f, fill)
            fill.color = palette.bg
            val cx = width / 2f
            val cy = height / 2f
            val unit = 5f * d
            if (playing) {
                canvas.drawRect(cx - unit, cy - unit, cx - unit / 3f, cy + unit, fill)
                canvas.drawRect(cx + unit / 3f, cy - unit, cx + unit, cy + unit, fill)
            } else {
                triangle.reset()
                triangle.moveTo(cx - unit * 0.7f, cy - unit)
                triangle.lineTo(cx + unit, cy)
                triangle.lineTo(cx - unit * 0.7f, cy + unit)
                triangle.close()
                canvas.drawPath(triangle, fill)
            }
        }
    }
}
