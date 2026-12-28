package com.gprayer.app.widget

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Shader
import android.graphics.Typeface
import com.gprayer.app.R
import com.gprayer.app.core.AppTheme
import com.gprayer.app.core.DayTimes
import com.gprayer.app.core.Fonts
import com.gprayer.app.core.Formats
import com.gprayer.app.core.LocaleHelper
import com.gprayer.app.core.NextInfo
import com.gprayer.app.core.Palette
import com.gprayer.app.core.Prayer
import com.gprayer.app.core.Prefs
import com.gprayer.app.core.TimesRepository
import java.time.ZonedDateTime
import kotlin.math.cos
import kotlin.math.min
import kotlin.math.sin

/**
 * The widget is drawn as one bitmap: a rounded card with a watch-dial ring around
 * the next prayer. RemoteViews cannot draw an arc, so the geometry is rendered here
 * and handed to the launcher as an image.
 */
object WidgetRenderer {

    /**
     * SPEC: day 1 — the countdown is no longer painted into the bitmap. The renderer
     * reports where it belongs and a Chronometer in the RemoteViews ticks it, so the
     * widget needs no per-minute alarm.
     */
    data class Countdown(
        val x: Float,
        val baseline: Float,
        val textSizePx: Float,
        val color: Int,
        val align: android.graphics.Paint.Align,
        val rtl: Boolean
    )

    data class Rendered(val bitmap: Bitmap, val countdown: Countdown?)

    fun render(context: Context, widthDp: Int, heightDp: Int, forceNight: Boolean? = null, forceStyle: String? = null): Bitmap =
        renderWithAnchor(context, widthDp, heightDp, forceNight, forceStyle).bitmap

    fun renderWithAnchor(context: Context, widthDp: Int, heightDp: Int, forceNight: Boolean? = null, forceStyle: String? = null): Rendered {
        Prefs.init(context)
        val localized = LocaleHelper.localized(context)
        val theme = when (forceNight) {
            null -> Prefs.theme
            true -> AppTheme.DARK
            else -> AppTheme.WHITE
        }
        val palette = Palette.of(context, theme)

        val dm = context.resources.displayMetrics
        val density = if (dm.density > 0f) dm.density else 1f
        val scaled = if (dm.scaledDensity > 0f) dm.scaledDensity else density

        val w = (widthDp * density).toInt().coerceIn(1, 1400)
        val h = (heightDp * density).toInt().coerceIn(1, 1400)
        val bitmap = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bitmap)

        val zone = Prefs.zone()
        val now = ZonedDateTime.now(zone)
        val today = TimesRepository.day(now.toLocalDate())
        val next = TimesRepository.next(now)
        val current = TimesRepository.current(now)
        val city = Prefs.city.ifBlank { localized.getString(R.string.city_unknown) }
        val hijri = Formats.hijri(localized, now.toLocalDate(), Prefs.hijriOffset)
        val remaining = Formats.countdown(next.remainingAt(now))
        val progress = next.progressAt(now)

        val art = Art(canvas, density, scaled, localized, palette)
        art.background(w, h)

        val wide = widthDp >= 200
        val tall = heightDp >= 170
        val style = forceStyle ?: Prefs.widgetStyle
        if (style == "bar") {
            bar(art, w, h, today, next, current, city)
        } else if (style == "minimal") {
            minimal(art, w, h, next, city, remaining, progress)
        } else if (style == "geometric") {
            when {
                wide && tall -> geoFull(art, w, h, today, next, current, city, hijri, remaining, progress, narrow = false)
                wide -> geoWide(art, w, h, today, next, current, city, hijri, remaining, progress)
                tall -> geoFull(art, w, h, today, next, current, city, hijri, remaining, progress, narrow = true)
                else -> geoCompact(art, w, h, next, city, remaining, progress)
            }
        } else {
            art.ornament(w, h)
            when {
                wide && tall -> full(art, w, h, today, next, current, city, hijri, remaining, progress, narrow = false)
                wide -> wide(art, w, h, today, next, current, city, hijri, remaining, progress)
                tall -> full(art, w, h, today, next, current, city, hijri, remaining, progress, narrow = true)
                else -> compact(art, w, h, next, city, remaining, progress)
            }
        }
        return Rendered(bitmap, art.anchor)
    }

    // ------------------------------------------------------------------ layouts

    private fun compact(
        art: Art, w: Int, h: Int, next: NextInfo, city: String, remaining: String, progress: Float
    ) {
        val pad = art.dp(11f)
        art.textFit(city, art.startX(pad, w), pad + art.dp(10f), w - pad * 2, 9.5f, 7f, art.palette.gold, art.bold, art.alignStart)

        val radius = min(w, h) * 0.225f
        val cx = w / 2f
        val cy = h * 0.575f
        art.ring(cx, cy, radius, art.dp(3.2f), progress)

        art.text(art.string(next.prayer.labelRes), cx, cy - art.dp(1f), 11f, art.palette.gold, art.bold, Paint.Align.CENTER)
        art.timeCentered(next.at, cx, cy + art.dp(13f), 15f, art.palette.text, 8f)
        art.countdownAnchor( cx, cy + radius + art.dp(14f), 10f, art.palette.muted, art.regular, Paint.Align.CENTER)
    }

    private fun wide(
        art: Art, w: Int, h: Int, today: DayTimes, next: NextInfo, current: Prayer?,
        city: String, hijri: String, remaining: String, progress: Float
    ) {
        val pad = art.dp(12f)
        val headerBaseline = pad + art.dp(9f)
        art.textFit(city, art.startX(pad, w), headerBaseline, (w - pad * 2) * 0.5f, 10f, 7.5f, art.palette.gold, art.bold, art.alignStart)
        art.text(hijri, art.endX(pad, w), headerBaseline, 9f, art.palette.muted, art.regular, art.alignEnd)

        val labelBaseline = headerBaseline + art.dp(14f)
        val nameBaseline = labelBaseline + art.dp(17f)
        val countBaseline = nameBaseline + art.dp(13f)

        art.text(art.string(R.string.next_prayer), art.startX(pad, w), labelBaseline, 8.5f, art.palette.muted, art.regular, art.alignStart)
        art.textFit(art.string(next.prayer.labelRes), art.startX(pad, w), nameBaseline, (w - pad * 2) * 0.45f, 16f, 11f, art.palette.gold, art.bold, art.alignStart)
        art.countdownAnchor( art.startX(pad, w), countBaseline, 10.5f, art.palette.muted, art.regular, art.alignStart)
        art.timeBeside(next.at, pad, w - pad, art.rtl, nameBaseline, 19f, art.palette.text, 9.5f)

        val rowTop = h - pad - art.dp(25f)
        val barY = (countBaseline + art.dp(4f)).coerceAtMost(rowTop - art.dp(5f))
        art.progressBar(pad, barY, w - pad, art.dp(2.5f), progress)

        val slot = (w - pad * 2).toFloat() / Prayer.all.size
        Prayer.all.forEachIndexed { index, prayer ->
            val centerX = pad + slot * index + slot / 2f
            val isCurrent = prayer == current
            val cell = slot - art.dp(3f)
            art.textFit(art.string(prayer.labelRes), centerX, rowTop + art.dp(6f), cell, 8.5f, 6f, art.palette.muted, art.regular, Paint.Align.CENTER)
            art.textFit(
                art.timeText(today.at(prayer)), centerX, rowTop + art.dp(16f), cell, 10.5f, 7f,
                if (isCurrent) art.palette.gold else art.palette.text, art.bold, Paint.Align.CENTER
            )
        }
    }

    private fun full(
        art: Art, w: Int, h: Int, today: DayTimes, next: NextInfo, current: Prayer?,
        city: String, hijri: String, remaining: String, progress: Float, narrow: Boolean
    ) {
        val pad = art.dp(if (narrow) 16f else 21f)
        val headerBaseline = pad + art.dp(8f)
        art.textFit(city, art.startX(pad, w), headerBaseline, (w - pad * 2) * 0.55f, if (narrow) 9.5f else 10.5f, 7f, art.palette.gold, art.bold, art.alignStart)
        art.text(hijri, art.endX(pad, w), headerBaseline, if (narrow) 8f else 9f, art.palette.muted, art.regular, art.alignEnd)

        val rowHeight = art.dp(if (narrow) 17f else 18f)
        val listHeight = rowHeight * Prayer.all.size
        val listTop = h - pad - listHeight

        val dialTop = headerBaseline + art.dp(10f)
        val dialBottom = listTop - art.dp(16f)
        val available = (dialBottom - dialTop).coerceAtLeast(art.dp(60f))
        val radius = min(min(w * 0.26f, available * 0.46f), art.dp(52f))
        val cx = w / 2f
        val cy = dialTop + available / 2f
        art.ring(cx, cy, radius, art.dp(if (narrow) 3f else 3.6f), progress)

        // No "next prayer" caption here: inside a dial this small it would cross the ring.
        art.textFit(art.string(next.prayer.labelRes), cx, cy - art.dp(3f), radius * 1.55f, if (narrow) 13f else 15f, 9f, art.palette.gold, art.bold, Paint.Align.CENTER)
        art.timeCentered(next.at, cx, cy + art.dp(14f), if (narrow) 15f else 18f, art.palette.text, if (narrow) 8f else 9f)
        art.countdownAnchor( cx, cy + radius + art.dp(13f), if (narrow) 9f else 10f, art.palette.muted, art.regular, Paint.Align.CENTER)

        var y = listTop
        for (prayer in Prayer.all) {
            val isCurrent = prayer == current
            if (isCurrent) art.highlight(pad * 0.4f, y, w - pad * 0.4f, y + rowHeight)
            val baseline = y + rowHeight / 2f + art.dp(3.6f)
            art.dot(art.startX(pad, w) + art.dp(1f), y + rowHeight / 2f, isCurrent)
            val nameX = art.startX(pad + art.dp(11f), w)
            art.textFit(
                art.string(prayer.labelRes), nameX, baseline, (w - pad * 2) * 0.5f,
                if (narrow) 10f else 11f, 8f,
                if (isCurrent) art.palette.gold else art.palette.text, art.regular, art.alignStart
            )
            art.text(
                art.timeText(today.at(prayer)), art.endX(pad + art.dp(4f), w), baseline, if (narrow) 10f else 11f,
                if (isCurrent) art.palette.gold else art.palette.muted, art.bold, art.alignEnd
            )
            y += rowHeight
        }
    }

    /**
     * Minimal: nothing but the next prayer, its time and the countdown.
     * Built for the small 2x2 home-screen slot.
     */
    private fun minimal(
        art: Art, w: Int, h: Int, next: NextInfo, city: String, remaining: String, progress: Float
    ) {
        val pad = art.dp(13f)
        art.textFit(city, art.startX(pad, w), pad + art.dp(9f), w - pad * 2, 9f, 6.5f, art.palette.muted, art.regular, art.alignStart)
        // «اسم الصلاة سطر، الوقت سطر، العدّاد سطر تحته»: العدّاد كان بيتكتب فوق الوقت
        // في الـ٢×٢، فالساعة تبان مرسومة فوق اسم الصلاة
        val nameBaseline = h * 0.34f
        art.textFit(art.string(next.prayer.labelRes), w / 2f, nameBaseline, w - pad * 2, 15f, 9f, art.palette.gold, art.bold, Paint.Align.CENTER)
        art.timeCentered(next.at, w / 2f, nameBaseline + art.dp(26f), 21f, art.palette.text, 9f)
        // «٢×٢: العدّاد بيتراكب فوق الوقت — لو المساحة مش كفاية العدّاد يختفي ويسيب الوقت»
        // (بلاغ محمد ٢٤ ديسمبر ٢٠٢٦، صورة من الجهاز): في ٢×٢ مفيش عدّاد خالص،
        // والاسم والوقت كل واحد في سطر لوحده. العدّاد لسه في المقاسات الكبيرة.
        art.progressBar(pad, h - art.dp(7f), w - pad, art.dp(2f), progress)
    }

    /** Bar: one line with all five prayers, for the 4x1 strip. */
    private fun bar(
        art: Art, w: Int, h: Int, today: DayTimes, next: NextInfo, current: Prayer?, city: String
    ) {
        val pad = art.dp(12f)
        val slot = (w - pad * 2).toFloat() / Prayer.all.size
        val nameBaseline = h / 2f - art.dp(1f)
        val timeBaseline = h / 2f + art.dp(13f)
        if (w > art.dp(300f)) {
            art.textFit(city, art.startX(pad, w), nameBaseline, slot * 0.9f, 9f, 6.5f, art.palette.gold, art.bold, art.alignStart)
        }
        Prayer.all.forEachIndexed { index, prayer ->
            val centerX = pad + slot * index + slot / 2f
            val isNext = prayer == next.prayer
            val isCurrent = prayer == current
            val cell = slot - art.dp(3f)
            art.textFit(art.string(prayer.labelRes), centerX, nameBaseline, cell, 8.5f, 6f, if (isNext) art.palette.gold else art.palette.muted, art.regular, Paint.Align.CENTER)
            art.textFit(
                art.timeText(today.at(prayer)), centerX, timeBaseline, cell, 11.5f, 7f,
                if (isCurrent || isNext) art.palette.gold else art.palette.text, art.bold, Paint.Align.CENTER
            )
        }
    }

    // ------------------------------------------------------------- geometric style

    private fun geoCompact(art: Art, w: Int, h: Int, next: NextInfo, city: String, remaining: String, progress: Float) {
        val pad = art.dp(13f)
        art.textFit(city, art.startX(pad, w), pad + art.dp(10f), w - pad * 2, 9.5f, 7f, art.palette.gold, art.bold, art.alignStart)
        art.rule(pad, pad + art.dp(18f), w - pad, art.dp(1f))
        art.textFit(art.string(next.prayer.labelRes), art.startX(pad, w), h * 0.46f, w - pad * 2, 17f, 11f, art.palette.text, art.bold, art.alignStart)
        art.timeAtStart(next.at, art.startX(pad, w), h * 0.46f + art.dp(26f), 22f, art.palette.gold, 9f)
        // ٢×٢ (الهندسي كمان): مفيش عدّاد — المساحة مش كفاية والعدّاد كان بيتراكب فوق الوقت
        art.progressBar(pad, h - pad - art.dp(4f), w - pad, art.dp(2f), progress)
    }

    private fun geoWide(
        art: Art, w: Int, h: Int, today: DayTimes, next: NextInfo, current: Prayer?,
        city: String, hijri: String, remaining: String, progress: Float
    ) {
        val pad = art.dp(14f)
        art.textFit(city, art.startX(pad, w), pad + art.dp(9f), (w - pad * 2) * 0.5f, 10f, 7.5f, art.palette.gold, art.bold, art.alignStart)
        art.text(hijri, art.endX(pad, w), pad + art.dp(9f), 9f, art.palette.muted, art.regular, art.alignEnd)
        art.rule(pad, pad + art.dp(17f), w - pad, art.dp(1f))

        val rowTop = h - pad - art.dp(20f)
        val nameBaseline = pad + art.dp(38f)
        art.textFit(art.string(next.prayer.labelRes), art.startX(pad, w), nameBaseline, (w - pad * 2) * 0.45f, 18f, 11f, art.palette.text, art.bold, art.alignStart)
        art.countdownAnchor( art.startX(pad, w), nameBaseline + art.dp(14f), 10.5f, art.palette.muted, art.regular, art.alignStart)
        art.timeBeside(next.at, pad, w - pad, art.rtl, nameBaseline, 22f, art.palette.gold, 10f)

        art.progressBar(pad, rowTop - art.dp(9f), w - pad, art.dp(2f), progress)
        val slot = (w - pad * 2).toFloat() / Prayer.all.size
        Prayer.all.forEachIndexed { index, prayer ->
            val centerX = pad + slot * index + slot / 2f
            val isCurrent = prayer == current
            val cell = slot - art.dp(3f)
            art.textFit(art.string(prayer.labelRes), centerX, rowTop + art.dp(6f), cell, 8.5f, 6f, art.palette.muted, art.regular, Paint.Align.CENTER)
            art.textFit(
                art.timeText(today.at(prayer)), centerX, rowTop + art.dp(16f), cell, 10.5f, 7f,
                if (isCurrent) art.palette.gold else art.palette.text, art.bold, Paint.Align.CENTER
            )
        }
    }

    private fun geoFull(
        art: Art, w: Int, h: Int, today: DayTimes, next: NextInfo, current: Prayer?,
        city: String, hijri: String, remaining: String, progress: Float, narrow: Boolean
    ) {
        val pad = art.dp(if (narrow) 13f else 17f)
        art.textFit(city, art.startX(pad, w), pad + art.dp(10f), (w - pad * 2) * 0.55f, if (narrow) 9.5f else 10.5f, 7f, art.palette.gold, art.bold, art.alignStart)
        art.text(hijri, art.endX(pad, w), pad + art.dp(10f), if (narrow) 8f else 9f, art.palette.muted, art.regular, art.alignEnd)
        art.rule(pad, pad + art.dp(18f), w - pad, art.dp(1f))

        val labelY = pad + art.dp(if (narrow) 34f else 40f)
        art.text(art.string(R.string.next_prayer), art.startX(pad, w), labelY, if (narrow) 8.5f else 9f, art.palette.muted, art.regular, art.alignStart)
        art.textFit(
            art.string(next.prayer.labelRes), art.startX(pad, w), labelY + art.dp(if (narrow) 24f else 32f),
            w - pad * 2, if (narrow) 20f else 24f, 12f, art.palette.text, art.bold, art.alignStart
        )
        art.timeAtStart(next.at, art.startX(pad, w), labelY + art.dp(if (narrow) 52f else 66f), if (narrow) 24f else 32f, art.palette.gold, if (narrow) 10f else 13f)
        art.countdownAnchor( art.startX(pad, w), labelY + art.dp(if (narrow) 68f else 84f), if (narrow) 10f else 11f, art.palette.muted, art.regular, art.alignStart)

        if (narrow) {
            val rowHeight = art.dp(17f)
            val listTop = h - pad - rowHeight * Prayer.all.size
            art.progressBar(pad, listTop - art.dp(9f), w - pad, art.dp(2f), progress)
            drawList(art, w, today, current, pad, w - pad, rowHeight, listTop, 10f)
        } else {
            // Wide: the five prayers sit in a 3 × 2 grid under the hero block.
            val gridTop = h - pad - art.dp(58f)
            art.progressBar(pad, gridTop - art.dp(14f), w - pad, art.dp(2f), progress)
            val cellWidth = (w - pad * 2) / 3f
            Prayer.all.forEachIndexed { index, prayer ->
                val column = index % 3
                val row = index / 3
                val cellLeft = pad + cellWidth * column
                val cellRight = cellLeft + cellWidth - art.dp(6f)
                val cellTop = gridTop + art.dp(30f) * row
                val isCurrent = prayer == current
                art.text(
                    art.string(prayer.labelRes), art.startX(cellLeft, w), cellTop + art.dp(9f), 8.5f,
                    if (isCurrent) art.palette.gold else art.palette.muted, art.regular, art.alignStart
                )
                art.text(
                    art.timeText(today.at(prayer)), art.endX(w - cellRight, w), cellTop + art.dp(21f), 11.5f,
                    if (isCurrent) art.palette.gold else art.palette.text, art.bold, art.alignEnd
                )
            }
        }
    }

    private fun drawList(
        art: Art, w: Int, today: DayTimes, current: Prayer?, left: Float, right: Float,
        rowHeight: Float, listTop: Float, textSize: Float
    ) {
        var y = listTop
        for (prayer in Prayer.all) {
            val isCurrent = prayer == current
            if (isCurrent) art.highlight(left - art.dp(4f), y, right + art.dp(4f), y + rowHeight)
            val baseline = y + rowHeight / 2f + art.dp(3.6f)
            art.dot(art.startX(left, w), y + rowHeight / 2f, isCurrent)
            art.textFit(
                art.string(prayer.labelRes), art.startX(left + art.dp(10f), w), baseline, (right - left) * 0.5f,
                textSize, 8f,
                if (isCurrent) art.palette.gold else art.palette.text, art.regular, art.alignStart
            )
            art.text(
                art.timeText(today.at(prayer)), art.endX(right, w), baseline, textSize,
                if (isCurrent) art.palette.gold else art.palette.muted, art.bold, art.alignEnd
            )
            y += rowHeight
        }
    }

    // ------------------------------------------------------------------ painter

    private class Art(
        val canvas: Canvas,
        val density: Float,
        val scaled: Float,
        val context: Context,
        val palette: Palette
    ) {
        val paint = Paint(Paint.ANTI_ALIAS_FLAG)
        val rtl: Boolean = LocaleHelper.isRtl(context)
        val alignStart: Paint.Align = if (rtl) Paint.Align.RIGHT else Paint.Align.LEFT
        val alignEnd: Paint.Align = if (rtl) Paint.Align.LEFT else Paint.Align.RIGHT
        val regular: Typeface = Fonts.regular(context)
        val bold: Typeface = Fonts.bold(context)
        val display: Typeface = Fonts.display(context)

        var anchor: Countdown? = null

        /** SPEC: day 1 — remember where the live countdown goes; the Chronometer draws it. */
        fun countdownAnchor(x: Float, y: Float, sizeSp: Float, color: Int, typeface: Typeface, align: Paint.Align) {
            anchor = Countdown(x, y, sizeSp * scaled, color, align, rtl)
        }

        fun dp(value: Float): Float = value * density
        fun string(resId: Int): String = context.getString(resId)
        fun timeText(time: ZonedDateTime): String = Formats.time(time, context)

        /** Draws text, shrinking it (then trimming) until it fits the width. */
        fun textFit(text: String, x: Float, y: Float, maxWidth: Float, sizeSp: Float, minSp: Float, color: Int, typeface: Typeface, align: Paint.Align) {
            var size = sizeSp
            paint.reset()
            paint.isAntiAlias = true
            paint.typeface = typeface
            paint.textSize = size * scaled
            var value = text
            while (paint.measureText(value) > maxWidth && size > minSp) {
                size -= 0.5f
                paint.textSize = size * scaled
            }
            while (value.length > 1 && paint.measureText(value) > maxWidth) {
                value = value.substring(0, value.length - 1)
            }
            if (value != text && value.isNotEmpty()) value = value.trimEnd() + "…"
            text(value, x, y, size, color, typeface, align)
        }

        /**
         * Big clock time placed on the side opposite the label: in RTL it starts at the
         * physical left edge, in LTR it ends at the physical right edge. Never clipped.
         */
        fun timeBeside(time: ZonedDateTime, leftEdge: Float, rightEdge: Float, rtlLayout: Boolean, baseline: Float, sizeSp: Float, color: Int, suffixSp: Float) {
            val (digits, suffix) = Formats.timeParts(context, time)
            paint.reset()
            paint.isAntiAlias = true
            paint.typeface = display
            paint.textSize = sizeSp * scaled
            val digitsWidth = paint.measureText(digits)
            paint.typeface = bold
            paint.textSize = suffixSp * scaled
            val suffixWidth = paint.measureText(suffix)
            val gap = dp(4f)
            val total = digitsWidth + gap + suffixWidth
            val left = if (rtlLayout) leftEdge else rightEdge - total
            paint.color = color
            paint.textAlign = Paint.Align.LEFT
            if (rtl) {
                paint.typeface = bold
                paint.textSize = suffixSp * scaled
                canvas.drawText(suffix, left, baseline, paint)
                paint.typeface = display
                paint.textSize = sizeSp * scaled
                canvas.drawText(digits, left + suffixWidth + gap, baseline, paint)
            } else {
                paint.typeface = display
                paint.textSize = sizeSp * scaled
                canvas.drawText(digits, left, baseline, paint)
                paint.typeface = bold
                paint.textSize = suffixSp * scaled
                canvas.drawText(suffix, left + digitsWidth + gap, baseline, paint)
            }
        }

        /** Hairline rule, the spine of the geometric layout. */
        fun rule(left: Float, y: Float, right: Float, thickness: Float) {
            paint.reset()
            paint.isAntiAlias = true
            paint.color = withAlpha(palette.gold, if (palette.night) 110 else 130)
            canvas.drawRect(left, y, right, y + thickness, paint)
        }

        /** Big clock time anchored on the start edge; in RTL the group grows leftwards. */
        fun timeAtStart(time: ZonedDateTime, x: Float, baseline: Float, sizeSp: Float, color: Int, suffixSp: Float) {
            val (digits, suffix) = Formats.timeParts(context, time)
            paint.reset()
            paint.isAntiAlias = true
            paint.typeface = display
            paint.textSize = sizeSp * scaled
            val digitsWidth = paint.measureText(digits)
            paint.typeface = bold
            paint.textSize = suffixSp * scaled
            val suffixWidth = paint.measureText(suffix)
            val gap = dp(5f)
            paint.color = color
            if (rtl) {
                // Right edge at x: digits first (rightmost), then the marker to their left.
                paint.textAlign = Paint.Align.RIGHT
                paint.typeface = display
                paint.textSize = sizeSp * scaled
                canvas.drawText(digits, x, baseline, paint)
                paint.typeface = bold
                paint.textSize = suffixSp * scaled
                canvas.drawText(suffix, x - digitsWidth - gap, baseline, paint)
            } else {
                paint.textAlign = Paint.Align.LEFT
                paint.typeface = display
                paint.textSize = sizeSp * scaled
                canvas.drawText(digits, x, baseline, paint)
                paint.typeface = bold
                paint.textSize = suffixSp * scaled
                canvas.drawText(suffix, x + digitsWidth + gap, baseline, paint)
            }
        }

        /** A thin double frame with small eight-point stars: the ornamental identity, kept quiet. */
        fun ornament(w: Int, h: Int) {
            paint.reset()
            paint.isAntiAlias = true
            paint.style = Paint.Style.STROKE
            paint.strokeWidth = dp(1f)
            paint.color = withAlpha(palette.gold, if (palette.night) 42 else 38)
            val inset = dp(6f)
            val radius = dp(16f)
            canvas.drawRoundRect(RectF(inset, inset, w - inset, h - inset), radius, radius, paint)
            paint.color = withAlpha(palette.gold, if (palette.night) 26 else 24)
            val inset2 = dp(9.5f)
            canvas.drawRoundRect(RectF(inset2, inset2, w - inset2, h - inset2), radius - dp(3f), radius - dp(3f), paint)

            if (h < dp(150f)) {
                paint.style = Paint.Style.FILL
                return
            }
            paint.color = withAlpha(palette.gold, if (palette.night) 60 else 50)
            paint.strokeWidth = dp(0.9f)
            val starRadius = dp(4f)
            val corners = listOf(
                inset2 + dp(6f) to inset2 + dp(6f),
                w - inset2 - dp(6f) to inset2 + dp(6f),
                inset2 + dp(6f) to h - inset2 - dp(6f),
                w - inset2 - dp(6f) to h - inset2 - dp(6f)
            )
            for ((cx, cy) in corners) {
                val path = android.graphics.Path()
                for (i in 0 until 16) {
                    val angle = Math.toRadians((i * 22.5 - 90).toDouble())
                    val r = if (i % 2 == 0) starRadius else starRadius * 0.45f
                    val x = cx + (cos(angle) * r).toFloat()
                    val y = cy + (sin(angle) * r).toFloat()
                    if (i == 0) path.moveTo(x, y) else path.lineTo(x, y)
                }
                path.close()
                canvas.drawPath(path, paint)
            }
            paint.style = Paint.Style.FILL
        }

        /** Thin progress line: the quiet "how far into the window" cue for the wide widget. */
        fun progressBar(left: Float, y: Float, right: Float, thickness: Float, progress: Float) {
            paint.reset()
            paint.isAntiAlias = true
            val radius = thickness / 2f
            paint.color = withAlpha(palette.muted, 60)
            canvas.drawRoundRect(RectF(left, y - radius, right, y + radius), radius, radius, paint)
            val filled = left + (right - left) * progress.coerceIn(0f, 1f)
            if (filled > left + radius) {
                paint.color = palette.gold
                canvas.drawRoundRect(RectF(left, y - radius, filled, y + radius), radius, radius, paint)
            }
        }

        /** Big clock time with a smaller AM/PM marker, kept centred as one group. */
        fun timeCentered(time: ZonedDateTime, cx: Float, baseline: Float, sizeSp: Float, color: Int, suffixSp: Float) {
            val (digits, suffix) = Formats.timeParts(context, time)
            paint.reset()
            paint.isAntiAlias = true
            paint.typeface = display
            paint.textSize = sizeSp * scaled
            val digitsWidth = paint.measureText(digits)
            paint.typeface = bold
            paint.textSize = suffixSp * scaled
            val suffixWidth = paint.measureText(suffix)
            val gap = dp(4f)
            val total = digitsWidth + gap + suffixWidth
            val left = cx - total / 2f
            paint.color = color
            paint.textAlign = Paint.Align.LEFT
            if (rtl) {
                paint.typeface = bold
                paint.textSize = suffixSp * scaled
                canvas.drawText(suffix, left, baseline, paint)
                paint.typeface = display
                paint.textSize = sizeSp * scaled
                canvas.drawText(digits, left + suffixWidth + gap, baseline, paint)
            } else {
                paint.typeface = display
                paint.textSize = sizeSp * scaled
                canvas.drawText(digits, left, baseline, paint)
                paint.typeface = bold
                paint.textSize = suffixSp * scaled
                canvas.drawText(suffix, left + digitsWidth + gap, baseline, paint)
            }
        }
        fun startX(pad: Float, w: Int): Float = if (rtl) w - pad else pad
        fun endX(pad: Float, w: Int): Float = if (rtl) pad else w - pad

        fun text(text: String, x: Float, y: Float, sizeSp: Float, color: Int, typeface: Typeface, align: Paint.Align) {
            paint.reset()
            paint.isAntiAlias = true
            paint.textSize = sizeSp * scaled
            paint.color = color
            paint.typeface = typeface
            paint.textAlign = align
            canvas.drawText(text, x, y, paint)
        }

        fun background(w: Int, h: Int) {
            val radius = dp(22f)
            val rect = RectF(0f, 0f, w.toFloat(), h.toFloat())
            paint.reset()
            paint.isAntiAlias = true
            paint.shader = LinearGradient(
                0f, 0f, w * 0.4f, h.toFloat(),
                if (palette.night) intArrayOf(palette.bgDeep, palette.bg)
                else intArrayOf(palette.bg, palette.card),
                null,
                Shader.TileMode.CLAMP
            )
            canvas.drawRoundRect(rect, radius, radius, paint)
            paint.shader = null
            paint.style = Paint.Style.STROKE
            paint.strokeWidth = dp(1f)
            paint.color = palette.stroke
            canvas.drawRoundRect(RectF(dp(0.5f), dp(0.5f), w - dp(0.5f), h - dp(0.5f)), radius, radius, paint)
            paint.style = Paint.Style.FILL
        }

        fun ring(cx: Float, cy: Float, radius: Float, stroke: Float, progress: Float) {
            // Dial ticks
            paint.reset()
            paint.isAntiAlias = true
            paint.style = Paint.Style.STROKE
            paint.strokeWidth = dp(1f)
            for (i in 0 until 60) {
                val angle = Math.toRadians((i * 6 - 90).toDouble())
                val major = i % 5 == 0
                paint.color = if (major) withAlpha(palette.gold, 110) else withAlpha(palette.muted, 55)
                val inner = radius + stroke * 0.5f + dp(3f)
                val outer = inner + if (major) dp(3.5f) else dp(2f)
                canvas.drawLine(
                    cx + (cos(angle) * inner).toFloat(), cy + (sin(angle) * inner).toFloat(),
                    cx + (cos(angle) * outer).toFloat(), cy + (sin(angle) * outer).toFloat(),
                    paint
                )
            }
            // Track
            paint.color = withAlpha(palette.muted, 70)
            paint.strokeWidth = stroke
            canvas.drawCircle(cx, cy, radius, paint)
            // Progress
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

        fun dot(x: Float, y: Float, current: Boolean) {
            paint.reset()
            paint.isAntiAlias = true
            paint.color = if (current) palette.gold else withAlpha(palette.muted, 90)
            canvas.drawCircle(x, y, dp(if (current) 2.6f else 2f), paint)
        }

        fun highlight(left: Float, top: Float, right: Float, bottom: Float) {
            paint.reset()
            paint.isAntiAlias = true
            paint.color = withAlpha(palette.gold, if (palette.night) 26 else 34)
            val r = dp(9f)
            canvas.drawRoundRect(RectF(left, top, right, bottom), r, r, paint)
        }

        private fun withAlpha(color: Int, alpha: Int): Int =
            (color and 0x00FFFFFF) or ((alpha.coerceIn(0, 255)) shl 24)
    }
}
