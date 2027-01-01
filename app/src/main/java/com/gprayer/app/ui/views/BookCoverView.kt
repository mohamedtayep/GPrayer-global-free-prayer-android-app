package com.gprayer.app.ui.views

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Shader
import android.graphics.Typeface
import android.view.View
import com.gprayer.app.core.Palette

/**
 * بند ٤٨ (3.0.0): غلاف جلد لكل كتاب في المكتبة — مرسوم جوه التطبيق (مش صورة)، بلون جلد
 * بيتحدد من اسم الكتاب، وإطار ذهبي رفيع والاسم محفور بحروف مذهبة في النص.
 * الحجم مش بيتأثر: الغلاف بيتكيّف مع أي مقاس كارت.
 */
internal class BookCoverView(
    context: Context,
    private val title: String,
    private val palette: Palette
) : View(context) {

    private val density = resources.displayMetrics.density
    private fun dp(value: Float) = value * density

    private val body = Paint(Paint.ANTI_ALIAS_FLAG)
    private val frame = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = dp(1.2f)
        color = palette.gold
    }
    private val gold = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = palette.gold
        textAlign = Paint.Align.CENTER
        typeface = Typeface.create(Typeface.SERIF, Typeface.BOLD)
    }
    private val rect = RectF()

    /**
     * لون الجلد من اسم الكتاب: نفس الكتاب دايماً نفس اللون، والكتب مختلفة عن بعضها.
     * بند ٣١ (من المراجعة): بيتحسب مرة واحدة — كان `get()` بيبني مصفوفتين في كل رسم.
     */
    private val leather: IntArray = run {
        val palettes = intArrayOf(
            0xFF5B3A29.toInt(), 0xFF3E5641.toInt(), 0xFF4A3B5C.toInt(),
            0xFF6B2D2D.toInt(), 0xFF2F4858.toInt(), 0xFF5C4A2F.toInt(),
            0xFF3B3B3B.toInt(), 0xFF4E3B2F.toInt()
        )
        val base = palettes[Math.abs(title.hashCode()) % palettes.size]
        intArrayOf(lighten(base, 0.18f), base, darken(base, 0.22f))
    }

    /**
     * بند ٣١ (من المراجعة): تقسيم الاسم على سطرين وقياسه كان بيتم في كل `onDraw`
     * (`title.split` + `measureText` في حلقتين). بقى مرة واحدة عند تغيّر المقاس.
     */
    private var titleLines: List<String> = emptyList()
    private var titleSize = 0f
    private var laidOutWidth = -1

    private fun layoutTitle() {
        val inset = dp(2f)
        val inner = RectF(inset, inset, width - inset, height - inset)
        inner.inset(dp(4f), dp(4f))
        val maxWidth = inner.width() - dp(8f)
        if (maxWidth <= 0f) return
        val words = title.split(" ")
        var size = dp(11f)
        gold.textSize = size
        var lines = wrap(words, maxWidth)
        if (lines.size > 2) {
            // اسم طويل: نصغّر لحد ما يدخل في سطرين
            while (lines.size > 2 && size > dp(7f)) {
                size -= dp(0.5f)
                gold.textSize = size
                lines = wrap(words, maxWidth)
            }
        }
        titleSize = size
        titleLines = if (lines.size > 2) lines.take(2) else lines
    }

    private fun wrap(words: List<String>, maxWidth: Float): List<String> {
        val lines = ArrayList<String>()
        var line = ""
        for (word in words) {
            val candidate = if (line.isEmpty()) word else "$line $word"
            if (gold.measureText(candidate) <= maxWidth) {
                line = candidate
            } else {
                if (line.isNotEmpty()) lines.add(line)
                line = word
            }
        }
        if (line.isNotEmpty()) lines.add(line)
        return lines
    }

    override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) {
        super.onSizeChanged(w, h, oldw, oldh)
        if (w != laidOutWidth) {
            laidOutWidth = w
            layoutTitle()
        }
    }

    private fun lighten(color: Int, amount: Float): Int = Color.rgb(
        (Color.red(color) + (255 - Color.red(color)) * amount).toInt().coerceIn(0, 255),
        (Color.green(color) + (255 - Color.green(color)) * amount).toInt().coerceIn(0, 255),
        (Color.blue(color) + (255 - Color.blue(color)) * amount).toInt().coerceIn(0, 255)
    )

    private fun darken(color: Int, amount: Float): Int = Color.rgb(
        (Color.red(color) * (1 - amount)).toInt().coerceIn(0, 255),
        (Color.green(color) * (1 - amount)).toInt().coerceIn(0, 255),
        (Color.blue(color) * (1 - amount)).toInt().coerceIn(0, 255)
    )

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        val inset = dp(2f)
        rect.set(inset, inset, width - inset, height - inset)
        val radius = dp(8f)
        val colors = leather
        body.shader = LinearGradient(
            rect.left, rect.top, rect.right, rect.bottom,
            colors, floatArrayOf(0f, 0.55f, 1f), Shader.TileMode.CLAMP
        )
        canvas.drawRoundRect(rect, radius, radius, body)
        body.shader = null

        // إطار ذهبي رفيع جوه الغلاف
        val inner = RectF(rect)
        inner.inset(dp(4f), dp(4f))
        canvas.drawRoundRect(inner, radius * 0.75f, radius * 0.75f, frame)

        // الاسم محفور بحروف مذهبة، بيتقسم على سطرين لو طويل — التقسيم محسوب مسبقًا
        if (titleLines.isEmpty()) layoutTitle()
        gold.textSize = titleSize
        val lineHeight = titleSize * 1.35f
        var y = rect.centerY() - (titleLines.size - 1) * lineHeight / 2f + titleSize / 3f
        for (text in titleLines) {
            canvas.drawText(text, rect.centerX(), y, gold)
            y += lineHeight
        }
    }
}
