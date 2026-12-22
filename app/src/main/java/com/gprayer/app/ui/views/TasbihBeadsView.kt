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
    private val cy: Float get() = height * 0.455f
    private val radius: Float get() = min(width * 0.395f, height * 0.315f)
    private val beadRadius: Float get() = radius * 0.072f
    private val tasselY: Float get() = cy + radius + dp(6f)

    // ------------------------------------------------------------------ drawing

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
        val shown = visual.roundToInt()
        val r = beadRadius
        for (i in 0 until BEADS) {
            val angle = Math.toRadians((90f + (i - visual) * STEP).toDouble())
            val bx = cx + (radius * cos(angle)).toFloat()
            val by = cy + (radius * sin(angle)).toFloat()
            val current = i == shown
            val passed = i < shown
            val size = when {
                i == BEADS - 1 -> r * 1.45f
                i == 10 || i == 21 -> r * 1.24f
                current -> r * 1.16f
                else -> r
            }
            if (current) {
                glowPaint.shader = RadialGradient(
                    bx, by, size * 2.3f,
                    intArrayOf(alpha(palette.gold, 0.40f), alpha(palette.gold, 0f)),
                    floatArrayOf(0f, 1f),
                    Shader.TileMode.CLAMP
                )
                canvas.drawCircle(bx, by, size * 2.3f, glowPaint)
                glowPaint.shader = null
            }
            val tones = beadTones(if (current) 2 else if (passed) 1 else 0)
            beadPaint.shader = RadialGradient(
                bx - size * 0.34f, by - size * 0.38f, size * 1.75f,
                intArrayOf(tones[0], tones[1], tones[2]),
                floatArrayOf(0f, 0.55f, 1f),
                Shader.TileMode.CLAMP
            )
            canvas.drawCircle(bx, by, size, beadPaint)
            beadPaint.shader = null
            if (i == 10 || i == 21 || i == BEADS - 1) {
                ringPaint.strokeWidth = dp(1.4f)
                ringPaint.color = alpha(palette.gold, if (night()) 0.85f else 0.95f)
                canvas.drawCircle(bx, by, size * 0.74f, ringPaint)
            }
        }
    }

    private fun night(): Boolean = palette.night

    /** Radial gradient stops for a bead: highlight, body, shadow. */
    private fun beadTones(state: Int): IntArray = when (state) {
        1 -> intArrayOf(0xFFFFF2D2.toInt(), palette.gold, 0xFF7E5F26.toInt())
        2 -> intArrayOf(0xFFFFFDF4.toInt(), 0xFFF1D9A6.toInt(), 0xFF9C7530.toInt())
        else -> if (palette.night) {
            intArrayOf(0xFF4C8B6D.toInt(), 0xFF1E4C3A.toInt(), 0xFF08221A.toInt())
        } else {
            intArrayOf(0xFF4F8A6C.toInt(), 0xFF235440.toInt(), 0xFF0C2A20.toInt())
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
        val y = tasselY
        val grow = 1f + holdProgress * 0.18f
        // The knot the beads gather at.
        beadPaint.shader = RadialGradient(
            cx - dp(3f), y - dp(3f), dp(14f),
            intArrayOf(0xFFFFF0C8.toInt(), palette.gold, 0xFF8A6A2E.toInt()),
            floatArrayOf(0f, 0.6f, 1f),
            Shader.TileMode.CLAMP
        )
        canvas.drawCircle(cx, y, dp(6.5f) * grow, beadPaint)
        beadPaint.shader = null
        // The cone the strands hang from.
        tasselPath.reset()
        tasselPath.moveTo(cx - dp(7f) * grow, y + dp(5f))
        tasselPath.lineTo(cx + dp(7f) * grow, y + dp(5f))
        tasselPath.lineTo(cx, y + dp(24f) * grow)
        tasselPath.close()
        beadPaint.color = palette.gold
        canvas.drawPath(tasselPath, beadPaint)
        // The strands.
        threadPaint.strokeWidth = dp(1.6f)
        threadPaint.color = alpha(palette.gold, 0.85f)
        for (k in -1..1) {
            canvas.drawLine(
                cx + k * dp(3f), y + dp(20f) * grow,
                cx + k * dp(6f), y + dp(34f) * grow,
                threadPaint
            )
        }
        if (holdProgress > 0f) {
            ringPaint.strokeWidth = dp(2.6f)
            ringPaint.color = alpha(palette.gold, 0.9f)
            arc.set(cx - dp(30f), y + dp(10f) - dp(30f), cx + dp(30f), y + dp(10f) + dp(30f))
            canvas.drawArc(arc, -90f, 360f * holdProgress, false, ringPaint)
        }
    }

    private fun drawText(canvas: Canvas) {
        val base = radius * 0.30f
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
