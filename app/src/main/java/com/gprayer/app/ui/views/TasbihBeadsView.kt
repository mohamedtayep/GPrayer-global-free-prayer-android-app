package com.gprayer.app.ui.views

import android.animation.ValueAnimator
import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RadialGradient
import android.graphics.RectF
import android.graphics.Shader
import android.util.AttributeSet
import android.view.HapticFeedbackConstants
import android.view.MotionEvent
import android.view.View
import android.view.animation.OvershootInterpolator
import com.gprayer.app.core.Fonts
import com.gprayer.app.core.Palette
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.sin

/**
 * The tasbih drawn in code: 33 beads on a thread that turns under a tassel that stays put.
 *
 * The thread moves, not the finger. The bead being counted sits at six o'clock against the
 * tassel; a tap turns the whole chain one bead further, so the next bead drops into place.
 * Nothing is a bitmap, so every bead stays sharp at any size and any font scale.
 */
class TasbihBeadsView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null
) : View(context, attrs) {

    companion object {
        const val BEADS = 33
        private const val STEP = 360f / BEADS
        private const val HOLD_MS = 1000L
        private const val SWIPE_DP = 26f
        private const val TAP_SLOP_MS = 800L
    }

    private val density = resources.displayMetrics.density
    private fun dp(value: Float) = value * density

    var palette: Palette = Palette.of(context)
        set(value) {
            field = value
            invalidate()
        }

    /** The dhikr written inside the circle. */
    var dhikrText: String = ""
        set(value) {
            field = value
            invalidate()
        }

    /** The small line under the dhikr: the round and, when there is one, the target. */
    var subText: String = ""
        set(value) {
            field = value
            invalidate()
        }

    /** Beads counted in this round, 0..33. */
    var count: Int = 0
        set(value) {
            val clamped = value.coerceIn(0, BEADS)
            val previous = field
            field = clamped
            if (width == 0) visual = clamped.toFloat() else if (clamped != previous) animateTo(clamped.toFloat())
            invalidate()
        }

    /** Set when the target is reached: taps stop counting until the tassel is held. */
    var locked: Boolean = false

    /** False when the screen itself takes the taps (the long-text layout counts anywhere). */
    var interactive: Boolean = true

    /** How large the middle line is drawn: the small counter shows a number, not a sentence. */
    var centreScale: Float = 1f
        set(value) {
            field = value
            invalidate()
        }

    var onBead: ((Int) -> Unit)? = null
    var onRoundComplete: (() -> Unit)? = null
    var onReset: (() -> Unit)? = null
    var onSwipe: ((Int) -> Unit)? = null

    private var visual = 0f
    private var turn: ValueAnimator? = null
    private var pulse = -1f
    private var pulseRun: ValueAnimator? = null
    private var holdProgress = 0f
    private var holdRun: ValueAnimator? = null
    private var holding = false

    private var downX = 0f
    private var downY = 0f
    private var downAt = 0L
    private var swiped = false

    private val beadPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val ringPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE }
    private val threadPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE }
    private val glowPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val textPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { textAlign = Paint.Align.CENTER }
    private val subPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { textAlign = Paint.Align.CENTER }
    private val tasselPath = Path()
    private val arc = RectF()

    init {
        textPaint.typeface = Fonts.display(context)
        subPaint.typeface = Fonts.regular(context)
    }

    private val cx: Float get() = width / 2f
    private val cy: Float get() = height * 0.50f
    private val radius: Float get() = min(width * 0.425f, height * 0.335f)
    private val beadRadius: Float get() = radius * 0.072f
    private val tasselY: Float get() = cy + radius + dp(20f)

    // ------------------------------------------------------------------ drawing

    /**
     * الحلقة دايمًا مربّع بحجم أصغر بُعد متاح: لو المساحة عريضة أو قصيرة،
     * الخرز ما بيتقصّش ولا بيتزنق في نص الشاشة.
     */
    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
        val w = MeasureSpec.getSize(widthMeasureSpec)
        val h = MeasureSpec.getSize(heightMeasureSpec)
        // لو بُعد لسه مش مقيس (٠) ناخد المتاح التاني، وممنوع ناخد الأكبر:
        // خد الأكبر مرة كان بيمدّ الأب لعرض الشاشة كلها ويزحلق الصفحة
        val side = when {
            w > 0 && h > 0 -> min(w, h)
            w > 0 -> w
            h > 0 -> h
            else -> 0
        }
        setMeasuredDimension(side, side)
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        if (radius <= 0f) return
        val night = palette.night

        // The glow behind the thread: a faint bloom in the dark theme, a warm wash in the light.
        val glowColor = if (night) alpha(palette.gold, 0.10f) else alpha(palette.gold, 0.14f)
        glowPaint.shader = RadialGradient(
            cx, cy, radius * 1.55f,
            intArrayOf(glowColor, alpha(glowColor, 0f)),
            floatArrayOf(0f, 1f),
            Shader.TileMode.CLAMP
        )
        canvas.drawCircle(cx, cy, radius * 1.55f, glowPaint)
        glowPaint.shader = null

        // The thread itself.
        threadPaint.strokeWidth = dp(2.2f)
        threadPaint.color = if (night) alpha(palette.stroke, 0.9f) else alpha(palette.stroke, 1f)
        canvas.drawCircle(cx, cy, radius, threadPaint)

        drawPulse(canvas)
        drawBeads(canvas)
        drawTassel(canvas)
        drawText(canvas)
    }

    private fun drawBeads(canvas: Canvas) {
        // The imam bead stands still at six o'clock against the tassel: it is the gate every
        // bead is counted through. The other 32 beads turn past it.
        val shown = visual.roundToInt().coerceIn(0, BEADS - 1)
        val r = beadRadius
        for (i in 0 until BEADS - 1) {
            val angle = Math.toRadians((90f + (i + 1 - visual) * STEP).toDouble())
            val bx = cx + (radius * cos(angle)).toFloat()
            val by = cy + (radius * sin(angle)).toFloat()
            val passed = i < shown - 1
            val size = when {
                i == 10 || i == 21 -> r * 1.24f
                else -> r
            }
            val tones = beadTones(if (passed) 1 else 0)
            beadPaint.shader = RadialGradient(
                bx - size * 0.34f, by - size * 0.38f, size * 1.75f,
                intArrayOf(tones[0], tones[1], tones[2]),
                floatArrayOf(0f, 0.55f, 1f),
                Shader.TileMode.CLAMP
            )
            canvas.drawCircle(bx, by, size, beadPaint)
            beadPaint.shader = null
            if (i == 10 || i == 21) {
                ringPaint.strokeWidth = dp(1.4f)
                ringPaint.color = alpha(palette.gold, if (palette.night) 0.85f else 0.95f)
                canvas.drawCircle(bx, by, size * 0.74f, ringPaint)
            }
        }
        drawImamBead(canvas, cx, cy + radius, r)
    }

    /**
     * The imam bead: a golden drop, round at the top and gently pointed at the tassel, standing
     * still at six o'clock. It is the bead being counted, so it carries the halo.
     */
    private fun drawImamBead(canvas: Canvas, bx: Float, by: Float, r: Float) {
        val w = r * 1.34f
        val h = r * 1.45f
        glowPaint.shader = RadialGradient(
            bx, by, w * 2.6f,
            intArrayOf(alpha(palette.gold, 0.42f), alpha(palette.gold, 0f)),
            floatArrayOf(0f, 1f),
            Shader.TileMode.CLAMP
        )
        canvas.drawCircle(bx, by, w * 2.6f, glowPaint)
        glowPaint.shader = null
        beadPaint.shader = RadialGradient(
            bx - w * 0.26f, by - h * 0.30f, w * 1.7f,
            intArrayOf(0xFFFFF6DC.toInt(), palette.gold, 0xFF7E5F26.toInt()),
            floatArrayOf(0f, 0.55f, 1f),
            Shader.TileMode.CLAMP
        )
        tasselPath.reset()
        tasselPath.moveTo(bx, by - h * 0.66f)
        tasselPath.cubicTo(bx + w * 0.62f, by - h * 0.52f, bx + w * 0.56f, by + h * 0.20f, bx, by + h * 0.70f)
        tasselPath.cubicTo(bx - w * 0.56f, by + h * 0.20f, bx - w * 0.62f, by - h * 0.52f, bx, by - h * 0.66f)
        tasselPath.close()
        canvas.drawPath(tasselPath, beadPaint)
        beadPaint.shader = null
        ringPaint.strokeWidth = dp(1.2f)
        ringPaint.color = alpha(palette.gold, 0.9f)
        canvas.drawCircle(bx, by - h * 0.88f, r * 0.26f, ringPaint)
    }

    private fun night(): Boolean = palette.night

    private fun lighten(color: Int, amount: Float): Int {
        val r = ((color shr 16 and 0xFF) + (255 - (color shr 16 and 0xFF)) * amount).toInt()
        val g = ((color shr 8 and 0xFF) + (255 - (color shr 8 and 0xFF)) * amount).toInt()
        val b = ((color and 0xFF) + (255 - (color and 0xFF)) * amount).toInt()
        return (0xFF shl 24) or (r shl 16) or (g shl 8) or b
    }

    private fun darken(color: Int, amount: Float): Int {
        val r = ((color shr 16 and 0xFF) * (1f - amount)).toInt()
        val g = ((color shr 8 and 0xFF) * (1f - amount)).toInt()
        val b = ((color and 0xFF) * (1f - amount)).toInt()
        return (0xFF shl 24) or (r shl 16) or (g shl 8) or b
    }

    /** Radial gradient stops for a bead: highlight, body, shadow. */
    private fun beadTones(state: Int): IntArray = when (state) {
        1 -> intArrayOf(0xFFFFF2D2.toInt(), palette.gold, 0xFF7E5F26.toInt())
        2 -> intArrayOf(0xFFFFE7B4.toInt(), 0xFFE2BC72.toInt(), 0xFF8A6526.toInt())
        // الخرزات بلون الهوية (خمري)، مش أخضر: الأخضر كان من الهوية القديمة
        else -> {
            val body = palette.accent
            intArrayOf(lighten(body, 0.35f), body, darken(body, 0.35f))
        }
    }

    private fun drawPulse(canvas: Canvas) {
        if (pulse < 0f) return
        val angle = Math.toRadians((90f - pulse * 360f).toDouble())
        val px = cx + (radius * cos(angle)).toFloat()
        val py = cy + (radius * sin(angle)).toFloat()
        glowPaint.shader = RadialGradient(
            px, py, dp(26f),
            intArrayOf(alpha(palette.gold, 0.75f), alpha(palette.gold, 0f)),
            floatArrayOf(0f, 1f),
            Shader.TileMode.CLAMP
        )
        canvas.drawCircle(px, py, dp(26f), glowPaint)
        glowPaint.shader = null
        beadPaint.shader = null
        beadPaint.color = palette.gold
        canvas.drawCircle(px, py, dp(4.5f), beadPaint)
    }

    private fun drawTassel(canvas: Canvas) {
        val y = tasselY - dp(4f)
        val grow = 1f + holdProgress * 0.16f
        beadPaint.shader = null
        beadPaint.color = palette.gold
        // Six strands, each curving out of the knot and falling, so it reads as thread.
        val strand = Path()
        for (k in 0..5) {
            val spread = (k - 2.5f) / 2.5f
            strand.reset()
            strand.moveTo(cx + spread * dp(2.2f), y)
            strand.cubicTo(
                cx + spread * dp(7f), y + dp(9f) * grow,
                cx + spread * dp(12f), y + dp(17f) * grow,
                cx + spread * dp(14f), y + dp(27f) * grow
            )
            threadPaint.strokeWidth = dp(1.5f)
            threadPaint.color = alpha(palette.gold, 0.92f)
            threadPaint.style = Paint.Style.STROKE
            canvas.drawPath(strand, threadPaint)
        }
        // The knot the strands come out of.
        canvas.drawCircle(cx, y, dp(4.2f) * grow, beadPaint)
        if (holdProgress > 0f) {
            ringPaint.strokeWidth = dp(2.4f)
            ringPaint.color = alpha(palette.gold, 0.9f)
            arc.set(cx - dp(26f), y + dp(10f) - dp(26f), cx + dp(26f), y + dp(10f) + dp(26f))
            canvas.drawArc(arc, -90f, 360f * holdProgress, false, ringPaint)
        }
    }

    private fun drawText(canvas: Canvas) {
        val base = radius * 0.30f * centreScale
        textPaint.textSize = base
        val maxWidth = radius * 1.34f
        var size = base
        while (textPaint.measureText(dhikrText) > maxWidth && size > dp(11f)) {
            size -= dp(1f)
            textPaint.textSize = size
        }
        textPaint.color = palette.text
        val dhikrBaseline = cy + size * 0.34f
        canvas.drawText(dhikrText, cx, dhikrBaseline, textPaint)

        subPaint.textSize = (size * 0.34f).coerceAtLeast(dp(9.5f))
        subPaint.color = palette.muted
        canvas.drawText(subText, cx, dhikrBaseline + size * 0.78f, subPaint)
    }

    // ------------------------------------------------------------------ turning

    private fun animateTo(target: Float) {
        turn?.cancel()
        if (target <= 0f) {
            visual = 0f
            invalidate()
            return
        }
        val from = visual
        turn = ValueAnimator.ofFloat(from, target).apply {
            duration = 240L
            interpolator = OvershootInterpolator(0.85f)
            addUpdateListener {
                visual = it.animatedValue as Float
                invalidate()
            }
            start()
        }
    }

    private fun pulseAlong() {
        pulseRun?.cancel()
        pulse = 0f
        pulseRun = ValueAnimator.ofFloat(0f, 1f).apply {
            duration = 760L
            addUpdateListener {
                pulse = it.animatedValue as Float
                invalidate()
            }
            start()
        }
    }

    // ------------------------------------------------------------------ touch

    override fun onTouchEvent(event: MotionEvent): Boolean {
        if (!interactive) return false
        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                downX = event.x
                downY = event.y
                downAt = System.currentTimeMillis()
                swiped = false
                if (inTassel(event.x, event.y)) startHold()
                return true
            }
            MotionEvent.ACTION_MOVE -> {
                if (holding) {
                    if (!inTassel(event.x, event.y, slack = dp(26f))) cancelHold()
                    return true
                }
                val dx = event.x - downX
                val dy = event.y - downY
                if (!swiped && abs(dx) > dp(SWIPE_DP) && abs(dx) > abs(dy)) {
                    swiped = true
                    onSwipe?.invoke(if (dx < 0f) 1 else -1)
                }
                return true
            }
            MotionEvent.ACTION_UP -> {
                if (holding) {
                    cancelHold()
                } else if (!swiped && System.currentTimeMillis() - downAt < TAP_SLOP_MS) {
                    tap()
                }
                return true
            }
            MotionEvent.ACTION_CANCEL -> {
                cancelHold()
                return true
            }
        }
        return super.onTouchEvent(event)
    }

    private fun inTassel(x: Float, y: Float, slack: Float = 0f): Boolean {
        val dx = x - cx
        val dy = y - (tasselY + dp(10f))
        return dx * dx + dy * dy <= (dp(34f) + slack) * (dp(34f) + slack)
    }

    /** One bead counted, the same path a tap takes - used by the screen tests. */
    fun countOnce() = tap()

    private fun tap() {
        if (locked) return
        val next = count + 1
        if (next > BEADS) return
        count = next
        val strong = next == 11 || next == 22
        performHapticFeedback(
            if (strong) HapticFeedbackConstants.LONG_PRESS else HapticFeedbackConstants.VIRTUAL_KEY
        )
        onBead?.invoke(next)
        if (next == BEADS) {
            pulseAlong()
            performHapticFeedback(HapticFeedbackConstants.LONG_PRESS)
            postDelayed({ performHapticFeedback(HapticFeedbackConstants.VIRTUAL_KEY) }, 110L)
            onRoundComplete?.invoke()
        }
    }

    private fun startHold() {
        holding = true
        holdRun?.cancel()
        holdRun = ValueAnimator.ofFloat(0f, 1f).apply {
            duration = HOLD_MS
            addUpdateListener {
                holdProgress = it.animatedValue as Float
                invalidate()
            }
            doOnComplete { finishHold() }
            start()
        }
    }

    private fun cancelHold() {
        if (!holding) return
        holding = false
        holdRun?.cancel()
        holdRun = null
        holdProgress = 0f
        invalidate()
    }

    private fun finishHold() {
        holding = false
        holdRun = null
        holdProgress = 0f
        invalidate()
        performHapticFeedback(HapticFeedbackConstants.LONG_PRESS)
        onReset?.invoke()
    }

    private fun alpha(color: Int, value: Float): Int {
        val a = (0xFF * value).roundToInt().coerceIn(0, 0xFF)
        return (color and 0x00FFFFFF) or (a shl 24)
    }

    private inline fun ValueAnimator.doOnComplete(crossinline block: () -> Unit) {
        addListener(object : android.animation.AnimatorListenerAdapter() {
            override fun onAnimationEnd(animation: android.animation.Animator) = block()
        })
    }
}
