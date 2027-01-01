package com.gprayer.app.ui.views

import android.animation.ValueAnimator
import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RectF
import android.util.AttributeSet
import android.view.View

/**
 * SPEC: one switch look for the whole app — a track with a thumb inside it. On is a filled gold
 * track with the thumb at the far end; off is an empty grey track with the thumb at the near end.
 * A ring-and-lamp reading was mistaken for a radio button, so the track itself is the state.
 */
class LampSwitchView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null,
    defStyle: Int = 0
) : View(context, attrs, defStyle) {

    var onColor: Int = Color.parseColor("#C9A45C")
    var offColor: Int = Color.parseColor("#3A3F3C")
    var ringColor: Int = Color.parseColor("#5A5F5C")
    var thumbColor: Int = Color.parseColor("#F3EFE6")

    /** 0 = off, 1 = on; the thumb slides between them so the change reads at a glance. */
    private var slide = 0f

    var isChecked: Boolean = false
        set(value) {
            if (field == value) return
            field = value
            contentDescription = if (value) "on" else "off"
            animateTo(if (value) 1f else 0f)
        }

    var onToggle: ((Boolean) -> Unit)? = null

    init {
        // SPEC: off looks the same on every screen - a warm mid grey track with a ring, never a
        // near-black pill that reads as switched on in the dark.
        val theme = com.gprayer.app.core.Palette.of(context)
        onColor = theme.gold
        offColor = theme.stroke
        ringColor = theme.muted
        thumbColor = if (theme.night) theme.text else theme.card
        isClickable = true
        isFocusable = true
        contentDescription = "off"
        setOnClickListener {
            // لمبة معطّلة = مؤشر حالة بس (بند ٢٨): مفيش تبديل من الشاشة دي.
            if (!isEnabled) return@setOnClickListener
            isChecked = !isChecked
            onToggle?.invoke(isChecked)
        }
    }

    private val paint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val track = RectF()
    private var animator: ValueAnimator? = null

    private fun dp(value: Float): Float = value * resources.displayMetrics.density

    private fun animateTo(target: Float) {
        animator?.cancel()
        if (!isAttachedToWindow || isInEditMode) {
            slide = target
            invalidate()
            return
        }
        animator = ValueAnimator.ofFloat(slide, target).apply {
            duration = 140L
            addUpdateListener {
                slide = it.animatedValue as Float
                invalidate()
            }
            start()
        }
    }

    override fun onAttachedToWindow() {
        super.onAttachedToWindow()
        slide = if (isChecked) 1f else 0f
    }

    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
        setMeasuredDimension(
            resolveSize(dp(54f).toInt(), widthMeasureSpec),
            resolveSize(dp(34f).toInt(), heightMeasureSpec)
        )
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        val trackH = dp(30f)
        val trackW = dp(50f)
        val left = (width - trackW) / 2f
        val top = (height - trackH) / 2f
        track.set(left, top, left + trackW, top + trackH)

        // The track carries the state: filled gold when on, empty grey when off.
        paint.style = Paint.Style.FILL
        paint.color = if (isChecked) onColor else offColor
        canvas.drawRoundRect(track, trackH / 2f, trackH / 2f, paint)
        paint.style = Paint.Style.STROKE
        paint.strokeWidth = dp(1f)
        paint.color = if (isChecked) onColor else ringColor
        canvas.drawRoundRect(track, trackH / 2f, trackH / 2f, paint)

        // The thumb sits inside the track and slides to the far end when on.
        val radius = trackH / 2f - dp(4f)
        val travel = trackW - 2 * (radius + dp(4f))
        val cx = track.left + radius + dp(4f) + travel * slide
        paint.style = Paint.Style.FILL
        paint.color = thumbColor
        canvas.drawCircle(cx, track.centerY(), radius, paint)
    }
}
