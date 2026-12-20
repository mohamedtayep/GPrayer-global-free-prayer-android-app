package com.gprayer.app.ui.views

import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.RectF
import android.view.View
import com.gprayer.app.core.Digits
import com.gprayer.app.core.Fonts

/**
 * SPEC: the user's decision (19 Dec) - the counter is a dial: a large circle that takes the tap,
 * the count in its middle, a ring that fills as the dhikr is counted, and the target under it.
 */
class TasbihDial(context: Context) : View(context) {

    var count: Int = 0
        set(value) { field = value; invalidate() }
    var target: Int = 33
        // SPEC: zero is «بلا نهاية». Clamping it to one here turned the endless counter into a
        // full ring with a target of ١ on the dial, which is the opposite of what was asked.
        set(value) { field = value.coerceAtLeast(0); invalidate() }
    var ringColor: Int = 0xFFE0BC77.toInt()
        set(value) { field = value; invalidate() }
    var inkColor: Int = 0xFFF1E6CE.toInt()
        set(value) { field = value; invalidate() }
    var mutedColor: Int = 0xFF9C9384.toInt()
        set(value) { field = value; invalidate() }
    var fillColor: Int = 0xFF15130F.toInt()
        set(value) { field = value; invalidate() }
    var onTap: (() -> Unit)? = null

    private val arc = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeCap = Paint.Cap.ROUND
    }
    private val disc = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL }
    private val edge = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE }
    private val number = Paint(Paint.ANTI_ALIAS_FLAG).apply { textAlign = Paint.Align.CENTER }
    private val under = Paint(Paint.ANTI_ALIAS_FLAG).apply { textAlign = Paint.Align.CENTER }
    private val box = RectF()

    init {
        isClickable = true
        setOnClickListener { onTap?.invoke() }
    }

    private fun dp(value: Float): Float = value * resources.displayMetrics.density

    override fun onDraw(canvas: Canvas) {
        val size = minOf(width, height).toFloat()
        val stroke = dp(6f)
        val pad = stroke * 1.6f
        box.set(
            (width - size) / 2f + pad,
            (height - size) / 2f + pad,
            (width + size) / 2f - pad,
            (height + size) / 2f - pad
        )
        disc.color = fillColor
        canvas.drawCircle(box.centerX(), box.centerY(), box.width() / 2f, disc)

        // the ring the count fills
        arc.color = (ringColor and 0x00FFFFFF) or 0x33000000
        arc.strokeWidth = stroke
        canvas.drawArc(box, 0f, 360f, false, arc)
        // SPEC: «بلا نهاية» is a target of zero, so the ring has no ratio to fill. It stays an
        // open circle instead of dividing by zero.
        if (target > 0) {
            val done = (count % target).let { if (it == 0 && count > 0) target else it }
            val sweep = 360f * done / target
            arc.color = ringColor
            canvas.drawArc(box, -90f, sweep, false, arc)
        }

        edge.color = (ringColor and 0x00FFFFFF) or 0x66000000
        edge.strokeWidth = dp(1.2f)
        canvas.drawCircle(box.centerX(), box.centerY(), box.width() / 2f - pad, edge)

        number.color = inkColor
        number.typeface = Fonts.display(context)
        number.textSize = box.width() * 0.34f
        canvas.drawText(Digits.of(count), box.centerX(), box.centerY() + number.textSize * 0.22f, number)

        under.color = mutedColor
        // SPEC: Amiri (Urdu, and the royal theme's body face) and the Latin face (Russian,
        // Turkish) carry no U+221E, so the endless marker would be a box there. Scheherazade does.
        // The label under the number is interface text: the normal family either way.
        under.typeface = Fonts.regular(context)
        under.textSize = box.width() * 0.085f
        val underText = if (target > 0) Digits.of(target) else "\u221E"
        canvas.drawText(underText, box.centerX(), box.centerY() + number.textSize * 0.62f, under)
    }
}
