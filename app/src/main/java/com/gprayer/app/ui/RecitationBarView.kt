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
import com.gprayer.app.core.Palette
import com.gprayer.app.core.QuranMeta
import com.gprayer.app.core.RecitationController
import com.gprayer.app.core.RecitationError
import com.gprayer.app.core.RecitationState

/**
 * The recitation bar: play or pause, the speed, how many times the passage and the ayah
 * repeat, "wait for the gap", and the passage itself from ayah to ayah.
 *
 * It owns no player. Everything it does goes through [RecitationController], so the bar,
 * the reader and the memorisation screen all hear the same state from one place.
 *
 * The host screen does two things: put this view under the page, and call [setVerse]
 * whenever the reader moves, so the bar knows which ayah is on screen.
 *
 * SPEC: day 11 - recitation bar inside the reader, ayah to ayah selection.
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

    private val playButton = PlayPauseView(context)
    private val nowLabel = label("", 14f, palette.muted)
    private val speedPill = chip(14f)
    private val speedsRow = LinearLayout(context)
    private val rangeLabel = label("", 17f, palette.text).apply {
        typeface = Fonts.display(context)
        textDirection = TEXT_DIRECTION_LTR
    }
    private val repeatRangeChip = chip(12.5f)
    private val repeatAyahChip = chip(12.5f)
    private val waitChip = chip(12.5f)

    private val listener = object : RecitationController.Listener {
        override fun onState(state: RecitationState) = render(state)

        override fun onRangeFinished() {
            playButton.playing = false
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

    /** The reader tells the bar which ayah the page is on; the passage follows it. */
    fun setVerse(surah: Int, ayah: Int) {
        val safeSurah = surah.coerceIn(1, QuranMeta.SURAH_COUNT)
        if (safeSurah != this.surah || ayah < from || ayah > to) {
            this.surah = safeSurah
            from = ayah
            to = ayah
        }
        controller?.select(this.surah, from, to)
        render(controller?.state ?: RecitationState())
    }

    /** The passage the bar is set to, for the host to highlight on the page. */
    fun selection(): Pair<Int, Int> = from to to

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
        playButton.setOnClickListener { togglePlay() }
        row1.addView(playButton)
        row1.addView(nowLabel)
        speedPill.layoutParams = LayoutParams(LayoutParams.WRAP_CONTENT, LayoutParams.WRAP_CONTENT).apply {
            marginStart = dp(12f)
        }
        row1.addView(speedPill)
        addView(row1)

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

        val rangeRow = LinearLayout(context).apply {
            orientation = HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            layoutParams = LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT).apply {
                topMargin = dp(12f)
            }
        }
        rangeRow.addView(label(context.getString(R.string.rec_range), 14f, palette.muted).apply {
            layoutParams = LayoutParams(LayoutParams.WRAP_CONTENT, LayoutParams.WRAP_CONTENT).apply {
                marginEnd = dp(10f)
            }
        })
        rangeRow.addView(rangeLabel)
        rangeRow.addView(View(context).apply {
            layoutParams = LayoutParams(0, 1, 1f)
        })
        val edit = label(context.getString(R.string.rec_edit), 14f, palette.gold)
        edit.layoutParams = LayoutParams(LayoutParams.WRAP_CONTENT, LayoutParams.WRAP_CONTENT)
        edit.setOnClickListener { pickRange() }
        rangeRow.addView(edit)
        addView(rangeRow)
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
        for (i in 0 until speedsRow.childCount) {
            val option = speedsRow.getChildAt(i) as TextView
            style(option, RecitationController.SPEEDS[i] == speed)
        }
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
        playButton.playing = state.playing
        nowLabel.text = when {
            state.waitingForGap -> context.getString(R.string.rec_waiting)
            state.ayah > 0 -> context.getString(R.string.rec_now, HifzDigits.of(state.ayah))
            else -> context.getString(R.string.rec_play)
        }
        paint()
        invalidate()
    }

    // ---- actions ----------------------------------------------------------

    private fun togglePlay() {
        val c = controller ?: return
        val state = c.state
        when {
            state.playing -> c.pause()
            state.waitingForGap -> c.resume()
            state.idle && state.ayah > 0 && state.surah == surah -> c.resume()
            else -> c.play(surah, from, to)
        }
    }

    private fun nextRepeat(current: Int): Int {
        val index = REPEATS.indexOf(current)
        return if (index < 0) REPEATS[0] else REPEATS[(index + 1) % REPEATS.size]
    }

    private fun speedText(value: Float): String = when (value) {
        1.25f -> "١٫٢٥×"
        1.5f -> "١٫٥×"
        1.75f -> "١٫٧٥×"
        else -> "١×"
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
