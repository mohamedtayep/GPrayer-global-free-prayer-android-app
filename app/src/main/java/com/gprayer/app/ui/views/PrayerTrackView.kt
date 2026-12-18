package com.gprayer.app.ui.views

import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Typeface
import android.util.AttributeSet
import android.view.View
import androidx.core.content.res.ResourcesCompat
import com.gprayer.app.R
import com.gprayer.app.core.Fonts
import com.gprayer.app.core.Palette
import com.gprayer.app.core.Prayer

/**
 * SPEC: design v19 screen 01 — the six prayers as one horizontal track: a 1dp line, a dot per
 * prayer, the current prayer's dot filled in copper, and a vertical marker standing on it.
 * Labels sit under the dots. Right to left: Fajr is the rightmost, which is the order the
 * Arabic reader expects.
 */
class PrayerTrackView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null,
    defStyle: Int = 0
) : View(context, attrs, defStyle) {

    private val palette = Palette.of(context)
    private val density = resources.displayMetrics.density

    private val line = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = palette.stroke
        strokeWidth = 1f * density
        style = Paint.Style.STROKE
    }
    private val dot = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL }
    private val dotRing = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = 1f * density
    }
    private val marker = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = 1.5f * density
    }
    private val labelPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        textSize = 10.5f * resources.displayMetrics.scaledDensity
        textAlign = Paint.Align.CENTER
    }

    private var labelTypeface: Typeface? = null
    private var current: Prayer? = null
    private var next: Prayer? = null

    init {
        labelTypeface = ResourcesCompat.getFont(context, R.font.tajawal_regular) ?: Typeface.DEFAULT
        labelPaint.typeface = labelTypeface
    }

    fun set(current: Prayer?, next: Prayer?) {
        this.current = current
        this.next = next
        invalidate()
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        val prayers = Prayer.all
        if (prayers.isEmpty()) return
        val padH = 8f * density
        val left = padH
        val right = width - padH
        val usable = right - left
        val step = usable / (prayers.size - 1).toFloat()
        val lineY = height * 0.42f

        canvas.drawLine(left, lineY, right, lineY, line)

        val r = 3.5f * density
        for ((index, prayer) in prayers.withIndex()) {
            // Right-to-left: index 0 (Fajr) sits at the right edge.
            val cx = right - index * step
            val isCurrent = prayer == current
            val isNext = prayer == next
            dot.color = if (isCurrent || isNext) palette.gold else palette.stroke
            dotRing.color = if (isCurrent || isNext) palette.gold else palette.stroke
            canvas.drawCircle(cx, lineY, r, dot)
            if (isCurrent) {
                // The marker: a short vertical line standing on the current prayer's dot.
                val top = lineY - 13f * density
                val bottom = lineY - 4f * density
                marker.color = palette.gold
                canvas.drawLine(cx, top, cx, bottom, marker)
            }
            labelPaint.color = if (isCurrent) palette.gold else palette.muted
            canvas.drawText(
                context.getString(prayer.labelRes),
                cx.coerceIn(left + step * 0.4f, right - step * 0.4f),
                height * 0.82f,
                labelPaint
            )
        }
    }
}
