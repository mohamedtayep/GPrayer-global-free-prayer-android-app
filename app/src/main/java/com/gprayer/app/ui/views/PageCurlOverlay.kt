package com.gprayer.app.ui.views

import android.animation.ValueAnimator
import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Path
import android.graphics.Shader
import android.util.AttributeSet
import android.view.MotionEvent
import android.view.ViewConfiguration
import android.view.animation.DecelerateInterpolator
import android.widget.FrameLayout
import kotlin.math.abs

/**
 * SPEC: the user's decision (20 Dec) - turning a page is the printed page being lifted and turned,
 * like a leaf of paper, not the whole screen sliding. The peel is one snapshot of the page drawn
 * with a curved edge and a shadow, so it costs one bitmap and no new layout: the page underneath,
 * with its text layer and its tajweed, is already the page being turned to and is never touched.
 *
 * The overlay only takes the gesture it is made for: a horizontal drag past the touch slop. A tap,
 * a long press and a pinch go straight through to the page, so the verse, the menu and the zoom
 * keep working exactly as they do in the continuous reader.
 */
class PageCurlOverlay @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null
) : FrameLayout(context, attrs) {

    /** A snapshot of the page as it stands, taken the moment the leaf starts to lift. */
    var snapshot: (() -> Bitmap?)? = null

    /** The reader shows the page being turned to, under the leaf. */
    var onPeelStart: ((delta: Int) -> Unit)? = null

    /** The leaf came all the way over: the reader keeps the page it now shows. */
    var onPeelCommit: ((delta: Int) -> Unit)? = null

    /** The leaf went back: the reader returns to the page it was on. */
    var onPeelCancel: ((delta: Int) -> Unit)? = null

    private val slop = ViewConfiguration.get(context).scaledTouchSlop
    private val paint = Paint(Paint.FILTER_BITMAP_FLAG or Paint.ANTI_ALIAS_FLAG)
    private val edge = Paint(Paint.ANTI_ALIAS_FLAG)
    private val shade = Paint(Paint.ANTI_ALIAS_FLAG)
    private val leaf = Path()

    private var downX = 0f
    private var downY = 0f
    private var delta = 0
    private var progress = 0f
    private var dragging = false
    private var bitmap: Bitmap? = null
    private var animator: ValueAnimator? = null

    init {
        setWillNotDraw(false)
        isClickable = false
        edge.style = Paint.Style.STROKE
        edge.color = 0x33FFFFFF
    }

    override fun onInterceptTouchEvent(ev: MotionEvent): Boolean {
        when (ev.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                downX = ev.x
                downY = ev.y
                dragging = false
            }
            MotionEvent.ACTION_MOVE -> {
                if (!dragging) {
                    val dx = ev.x - downX
                    val dy = ev.y - downY
                    // A sideways drag is a page turn; anything else belongs to the page.
                    if (abs(dx) > slop && abs(dx) > abs(dy) * 1.4f) {
                        begin(dx)
                        return dragging
                    }
                }
            }
        }
        return dragging
    }

    override fun onTouchEvent(ev: MotionEvent): Boolean {
        when (ev.actionMasked) {
            MotionEvent.ACTION_MOVE -> {
                if (dragging) move(ev.x)
                return true
            }
            MotionEvent.ACTION_UP -> {
                if (dragging) finish()
                return true
            }
            MotionEvent.ACTION_CANCEL -> {
                if (dragging) release(false)
                return true
            }
        }
        return dragging
    }

    private fun begin(dx: Float) {
        delta = if (dx > 0) -1 else 1
        val shot = snapshot?.invoke()
        if (shot == null) {
            dragging = false
            return
        }
        animator?.cancel()
        bitmap = shot
        progress = 0f
        dragging = true
        onPeelStart?.invoke(delta)
        invalidate()
    }

    private fun move(x: Float) {
        val width = width.toFloat().coerceAtLeast(1f)
        progress = (((x - downX) * -delta) / width).coerceIn(0f, 1f)
        invalidate()
    }

    private fun finish() {
        val turn = progress > 0.3f
        animate(if (turn) 1f else 0f) { release(turn) }
    }

    private fun release(turn: Boolean) {
        dragging = false
        bitmap = null
        progress = 0f
        invalidate()
        if (turn) onPeelCommit?.invoke(delta) else onPeelCancel?.invoke(delta)
    }

    private fun animate(target: Float, done: () -> Unit) {
        animator?.cancel()
        val from = progress
        animator = ValueAnimator.ofFloat(from, target).apply {
            duration = (220 * abs(target - from)).toLong().coerceAtLeast(90L)
            interpolator = DecelerateInterpolator()
            addUpdateListener {
                progress = it.animatedValue as Float
                invalidate()
            }
            addListener(object : android.animation.AnimatorListenerAdapter() {
                override fun onAnimationEnd(animation: android.animation.Animator) {
                    done()
                }
            })
            start()
        }
    }

    override fun dispatchDraw(canvas: Canvas) {
        super.dispatchDraw(canvas)
        val page = bitmap ?: return
        if (progress <= 0f) return
        val w = width.toFloat()
        val h = height.toFloat()
        // The leaf slides off to the side it is being turned towards, its lifted edge bowed and
        // shadowed, and the page underneath shows in what it uncovers.
        val travel = progress * w
        val x0 = if (delta > 0) travel else -travel
        val bow = w * 0.05f * progress
        leaf.reset()
        leaf.moveTo(x0, 0f)
        leaf.quadTo(x0 - bow * delta, h * 0.5f, x0, h)
        leaf.lineTo(x0 + w, h)
        leaf.lineTo(x0 + w, 0f)
        leaf.close()
        canvas.save()
        canvas.clipPath(leaf)
        canvas.drawBitmap(page, x0, 0f, paint)
        // The paper's own shading: darker along the lifted edge, so the leaf reads as a curve.
        val from = if (delta > 0) x0 - bow else x0 + bow
        shade.shader = LinearGradient(
            from, 0f, x0 + bow * delta, 0f,
            intArrayOf(0x00000000, 0x44000000, 0x00000000),
            floatArrayOf(0f, 0.6f, 1f),
            Shader.TileMode.CLAMP
        )
        val bounds = android.graphics.RectF()
        leaf.computeBounds(bounds, true)
        canvas.drawRect(bounds, shade)
        canvas.restore()
    }

    override fun onDetachedFromWindow() {
        animator?.cancel()
        bitmap = null
        super.onDetachedFromWindow()
    }
}
