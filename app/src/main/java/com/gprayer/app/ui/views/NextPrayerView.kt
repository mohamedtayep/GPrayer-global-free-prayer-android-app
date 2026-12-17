package com.gprayer.app.ui.views

import android.content.Context
import android.graphics.Canvas
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.RadialGradient
import android.graphics.RectF
import android.graphics.Shader
import android.graphics.Typeface
import android.os.Handler
import android.os.Looper
import android.util.AttributeSet
import android.view.View
import com.gprayer.app.R
import com.gprayer.app.core.Fonts
import com.gprayer.app.core.Formats
import com.gprayer.app.core.NextInfo
import com.gprayer.app.core.Palette
import com.gprayer.app.core.Prefs
import java.time.ZonedDateTime
import kotlin.math.cos
import kotlin.math.min
import kotlin.math.sin

/**
 * The hero of the main screen: a watch dial showing the next prayer, its time and
 * a live countdown, with the arc filling as the current window runs out.
 */
class NextPrayerView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null,
    defStyleAttr: Int = 0
) : View(context, attrs, defStyleAttr) {

    private val palette: Palette = Palette.of(context)
    private val regular: Typeface = Fonts.regular(context)
    private val bold: Typeface = Fonts.bold(context)
    private val display: Typeface = Fonts.display(context)
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG)

    private var next: NextInfo? = null
    private var now: ZonedDateTime = ZonedDateTime.now(Prefs.zone())
    private val handler = Handler(Looper.getMainLooper())
    private val ticker = object : Runnable {
        override fun run() {
            now = ZonedDateTime.now(Prefs.zone())
            invalidate()
            handler.postDelayed(this, 1000)
        }
    }

    fun setNext(next: NextInfo, now: ZonedDateTime = ZonedDateTime.now(Prefs.zone())) {
        this.next = next
        this.now = now
        contentDescription = buildContentDescription(next)
        invalidate()
    }

    private fun buildContentDescription(info: NextInfo?): String? {
        if (info == null) return null
        val name = context.getString(info.prayer.labelRes)
        val time = Formats.time(info.at, context)
        val remaining = Formats.countdown(info.remainingAt(now))
        return "$name $time — $remaining"
    }

    override fun onAttachedToWindow() {
        super.onAttachedToWindow()
        handler.post(ticker)
    }

    override fun onDetachedFromWindow() {
        handler.removeCallbacks(ticker)
        super.onDetachedFromWindow()
    }

    private fun dp(value: Float): Float = value * resources.displayMetrics.density
    private fun sp(value: Float): Float = value * resources.displayMetrics.scaledDensity

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        val info = next ?: return
        val w = width.toFloat()
        val h = height.toFloat()
        val cx = w / 2f
        val cy = h * 0.46f
        val radius = min(w * 0.33f, h * 0.40f)

        // Soft glow inside the dial
        paint.reset()
        paint.isAntiAlias = true
        paint.shader = RadialGradient(
            cx, cy, radius * 1.05f,
            intArrayOf(withAlpha(palette.gold, if (palette.night) 26 else 30), 0x00000000),
            floatArrayOf(0f, 1f), Shader.TileMode.CLAMP
        )
        canvas.drawCircle(cx, cy, radius * 1.05f, paint)
        paint.shader = null

        drawDial(canvas, cx, cy, radius, info.progressAt(now))

        paint.reset()
        paint.isAntiAlias = true

        // "Next prayer" label
        text(canvas, context.getString(R.string.next_prayer), cx, cy - radius * 0.60f, 11f, palette.muted, regular, Paint.Align.CENTER)
        // Prayer name
        text(canvas, context.getString(info.prayer.labelRes), cx, cy - radius * 0.16f, 21f, palette.gold, bold, Paint.Align.CENTER)
        // Time, with a smaller AM/PM marker beside it
        drawTime(canvas, info.at, cx, cy + radius * 0.24f, 33f, palette.text, 15f)
        // Countdown
        text(canvas, Formats.countdown(info.remainingAt(now)), cx, cy + radius * 0.62f, 14f, palette.muted, bold, Paint.Align.CENTER)

        // Current window, as a quiet caption under the dial
        val caption = "${context.getString(info.previous.labelRes)} – ${context.getString(info.prayer.labelRes)}"
        text(canvas, caption, cx, cy + radius + dp(34f), 11.5f, palette.muted, regular, Paint.Align.CENTER)
    }

    private fun drawDial(canvas: Canvas, cx: Float, cy: Float, radius: Float, progress: Float) {
        val stroke = dp(4.5f)
        paint.reset()
        paint.isAntiAlias = true
        paint.style = Paint.Style.STROKE
        paint.strokeWidth = dp(1f)

        for (i in 0 until 60) {
            val angle = Math.toRadians((i * 6 - 90).toDouble())
            val major = i % 5 == 0
            paint.color = if (major) withAlpha(palette.gold, 130) else withAlpha(palette.muted, 60)
            val inner = radius + stroke * 0.5f + dp(6f)
            val outer = inner + if (major) dp(6f) else dp(3f)
            canvas.drawLine(
                cx + (cos(angle) * inner).toFloat(), cy + (sin(angle) * inner).toFloat(),
                cx + (cos(angle) * outer).toFloat(), cy + (sin(angle) * outer).toFloat(),
                paint
            )
        }

        paint.color = withAlpha(palette.muted, 60)
        paint.strokeWidth = stroke
        canvas.drawCircle(cx, cy, radius, paint)

        if (progress > 0.001f) {
            paint.color = palette.text
            paint.alpha = 255
            paint.shader = LinearGradient(
                cx - radius, cy - radius, cx + radius, cy + radius,
                intArrayOf(palette.gold, palette.accent), null, Shader.TileMode.CLAMP
            )
            paint.strokeCap = Paint.Cap.ROUND
            paint.strokeWidth = stroke
            val rect = RectF(cx - radius, cy - radius, cx + radius, cy + radius)
            canvas.drawArc(rect, -90f, 360f * progress.coerceIn(0f, 1f), false, paint)
            paint.shader = null
            paint.strokeCap = Paint.Cap.BUTT
        }
        paint.style = Paint.Style.FILL
    }

    private fun drawTime(canvas: Canvas, at: ZonedDateTime, cx: Float, baseline: Float, sizeSp: Float, color: Int, suffixSp: Float) {
        // Take the string the prayer list shows and split it, so the marker on the card
        // can never disagree with the marker in the list.
        val full = Formats.time(at, context)
        val digits = full.substringBefore(' ')
        val suffix = full.substringAfter(' ', "").trim()
        val rtl = com.gprayer.app.core.LocaleHelper.isRtl(context)

        paint.reset()
        paint.isAntiAlias = true
        paint.typeface = display
        paint.textSize = sp(sizeSp)
        val digitsWidth = paint.measureText(digits)

        paint.typeface = bold
        paint.textSize = sp(suffixSp)
        val suffixWidth = paint.measureText(suffix)
        val gap = dp(5f)

        val total = digitsWidth + gap + suffixWidth
        val left = cx - total / 2f
        paint.color = color
        paint.textAlign = Paint.Align.LEFT
        paint.typeface = display
        paint.textSize = sp(sizeSp)
        if (rtl) {
            paint.typeface = bold
            paint.textSize = sp(suffixSp)
            canvas.drawText(suffix, left, baseline, paint)
            paint.typeface = display
            paint.textSize = sp(sizeSp)
            canvas.drawText(digits, left + suffixWidth + gap, baseline, paint)
        } else {
            canvas.drawText(digits, left, baseline, paint)
            paint.typeface = bold
            paint.textSize = sp(suffixSp)
            canvas.drawText(suffix, left + digitsWidth + gap, baseline, paint)
        }
    }

    private fun text(canvas: Canvas, value: String, x: Float, y: Float, sizeSp: Float, color: Int, typeface: Typeface, align: Paint.Align) {
        paint.reset()
        paint.isAntiAlias = true
        paint.textSize = sp(sizeSp)
        paint.color = color
        paint.typeface = typeface
        paint.textAlign = align
        canvas.drawText(value, x, y, paint)
    }

    private fun withAlpha(color: Int, alpha: Int): Int =
        (color and 0x00FFFFFF) or ((alpha.coerceIn(0, 255)) shl 24)
}
