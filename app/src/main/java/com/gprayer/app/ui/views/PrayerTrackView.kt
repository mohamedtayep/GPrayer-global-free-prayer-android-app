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
    /**
     * بند ٣١ (من المراجعة): الأسماء وأكبر حجم خط بيتحسبوا مرة واحدة عند تغيّر المقاس،
     * مش في كل `onDraw` — كان كل رسم بينده `getString` لكل صلاة و`measureText` في حلقة.
     */
    private val labels: List<String> = Prayer.all.map { context.getString(it.labelRes) }

    /** أكبر حجم خط يخلي كل اسم داخل مساحته (المسافة بين نقطتين) من غير تداخل. */
    private fun labelSize(step: Float): Float {
        var size = 9.5f * resources.displayMetrics.scaledDensity
        while (size > 6f * resources.displayMetrics.scaledDensity) {
            labelPaint.textSize = size
            val widest = labels.maxOf { labelPaint.measureText(it) }
            if (widest <= step * 0.94f) break
            size -= 0.25f * resources.displayMetrics.scaledDensity
        }
        return size
    }

    /** محسوب في `onSizeChanged` — الرسم بيستخدمه زي ما هو. */
    private var fittedLabelSize = 0f
    private var labelStep = -1f

    private val labelPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        textSize = 10.5f * resources.displayMetrics.scaledDensity
        textAlign = Paint.Align.CENTER
    }

    private var labelTypeface: Typeface? = null
    private var current: Prayer? = null
    private var next: Prayer? = null

    /** How far the wait between the two prayers has gone: 0 at the previous, 1 at the next. */
    private var fraction = 0f

    init {
        labelTypeface = com.gprayer.app.core.Fonts.regular(context)
        labelPaint.typeface = labelTypeface
    }

    fun set(current: Prayer?, next: Prayer?, fraction: Float = 0f) {
        this.current = current
        this.next = next
        this.fraction = fraction.coerceIn(0f, 1f)
        invalidate()
    }

    override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) {
        super.onSizeChanged(w, h, oldw, oldh)
        val padH = 26f * density
        val step = ((w - padH) - padH) / (Prayer.all.size - 1).coerceAtLeast(1).toFloat()
        if (step != labelStep) {
            labelStep = step
            fittedLabelSize = labelSize(step)
        }
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        val prayers = Prayer.all
        if (prayers.isEmpty()) return
        // inset متساوي على الجهتين: «العشاء» كانت لازقة في الحرف الشمال
        val padH = 26f * density
        val left = padH
        val right = width - padH
        val usable = right - left
        val step = usable / (prayers.size - 1).toFloat()
        val lineY = height * 0.42f
        if (fittedLabelSize <= 0f) fittedLabelSize = labelSize(step)

        canvas.drawLine(left, lineY, right, lineY, line)

        // SPEC: the marker stands where the clock actually is — between the prayer in effect
        // and the one being waited for, by the same ratio the period bar uses.
        val currentIndex = prayers.indexOf(current).takeIf { it >= 0 } ?: 0
        val markerX = right - (currentIndex + fraction) * step
        // الهوية: النبيتي هو اللون النشط، والذهبي للزخرفة بس
        marker.color = palette.accent
        canvas.drawLine(markerX, lineY - 13f * density, markerX, lineY - 4f * density, marker)

        val r = 3.5f * density
        for ((index, prayer) in prayers.withIndex()) {
            // Right-to-left: index 0 (Fajr) sits at the right edge.
            val cx = right - index * step
            val isCurrent = prayer == current
            val isNext = prayer == next
            // SPEC: the copper dot marks the prayer being waited for; the marker says where
            // the clock is between the two.
            dot.color = if (isNext) palette.accent else palette.stroke
            dotRing.color = if (isNext) palette.accent else palette.stroke
            canvas.drawCircle(cx, lineY, r, dot)
            labelPaint.color = if (isCurrent) palette.accent else palette.muted
            // قرار محمد (٢٩ ديسمبر): الأسماء كانت على صفّين متبادلين (الفجر فوق، الشروق تحت…)
            // فترتيب القراءة مش واضح. صف واحد بترتيب زمني، والنص بيصغر لحد ما كل اسم يوسع
            // فوق نقطته من غير ما يلمس اللي جنبه.
            labelPaint.textSize = fittedLabelSize
            val label = labels[index]
            val labelWidth = labelPaint.measureText(label)
            val centerX = cx.coerceIn(left + labelWidth / 2f, right - labelWidth / 2f)
            canvas.drawText(label, centerX - labelWidth / 2f, height * 0.86f, labelPaint)
        }
    }
}
