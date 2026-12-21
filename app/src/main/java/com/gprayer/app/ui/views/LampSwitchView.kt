package com.gprayer.app.ui.views

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.util.AttributeSet
import android.view.View

/**
 * SPEC: one switch look for the whole app — a ring with a lamp inside. Green lamp means on,
 * dark lamp means off, and the whole control is a comfortable touch target.
 */
class LampSwitchView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null,
    defStyle: Int = 0
) : View(context, attrs, defStyle) {

    // SPEC: the lamp is the app's own gold, never the platform green.
    var onColor: Int = Color.parseColor("#C9A45C")
    var offColor: Int = Color.parseColor("#4A4A4A")
    var ringColor: Int = Color.parseColor("#8A8A8A")

    var isChecked: Boolean = false
        set(value) {
            field = value
            contentDescription = if (value) "on" else "off"
            invalidate()
        }

    var onToggle: ((Boolean) -> Unit)? = null

    init {
        isClickable = true
        isFocusable = true
        contentDescription = "off"
        setOnClickListener {
            isChecked = !isChecked
            onToggle?.invoke(isChecked)
        }
    }

    private val paint = Paint(Paint.ANTI_ALIAS_FLAG)

    private fun dp(value: Float): Float = value * resources.displayMetrics.density

    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
        val size = dp(48f).toInt()
        setMeasuredDimension(
            resolveSize(size, widthMeasureSpec),
            resolveSize(size, heightMeasureSpec)
        )
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        val cx = width / 2f
        val cy = height / 2f
        val ring = dp(14f)
        paint.style = Paint.Style.STROKE
        paint.strokeWidth = dp(1.5f)
        paint.color = if (isChecked) onColor else ringColor
        canvas.drawCircle(cx, cy, ring, paint)
        paint.style = Paint.Style.FILL
        paint.color = if (isChecked) onColor else offColor
        canvas.drawCircle(cx, cy, dp(8f), paint)
    }
}
