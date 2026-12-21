package com.gprayer.app.ui.views

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.RectF
import android.text.Layout
import android.text.SpannableStringBuilder
import android.text.Spannable
import android.text.Spanned
import android.text.StaticLayout
import android.text.TextPaint
import android.text.style.AlignmentSpan
import android.text.style.ReplacementSpan
import android.text.style.ClickableSpan
import android.text.style.ForegroundColorSpan
import android.text.style.LineBackgroundSpan
import android.text.style.RelativeSizeSpan
import android.util.AttributeSet
import android.util.TypedValue
import android.view.GestureDetector
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.widget.FrameLayout
import android.widget.TextView
import androidx.core.content.ContextCompat
import com.gprayer.app.R
import com.gprayer.app.core.Digits
import com.gprayer.app.core.Fonts
import com.gprayer.app.core.Prefs
import com.gprayer.app.core.TafsirPack
import com.gprayer.app.core.Palette
import com.gprayer.app.core.QuranDisplay
import com.gprayer.app.core.QuranMeta
import com.gprayer.app.core.QuranPages

/**
 * One page of the mushaf written in the app's own script font: the same 604 pages and the
 * same verses on each page as the printed sheet, so a mark saved here opens on the same
 * page in the artwork and back again.
 *
 * The setting follows the printed page: a surah band where a surah starts, the basmala
 * under it, the verses running on with the end-of-ayah mark inside the line after the
 * verse's last word, and the page number below. Every line is centred, as the printed
 * page sets it, and the size is chosen so the page's own verses fill the sheet.
 */
class WrittenPageView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null
) : FrameLayout(context, attrs) {

    var onAyahClick: ((surah: Int, ayah: Int) -> Unit)? = null

    /** SPEC: a long press on a verse selects it; the reader's small bar acts on the selection. */
    var onAyahLongPress: ((surah: Int, ayah: Int) -> Unit)? = null

    private var downX = 0f
    private var downY = 0f
    private var selectionSpan: android.text.style.BackgroundColorSpan? = null

    /** The verse the selection began on, while a drag is extending it. */
    private var anchor: Pair<Int, Int>? = null

    /** Runs while the finger drags after a long press, with the range the finger now covers. */
    var onAyahRangeChanged: ((surah: Int, fromAyah: Int, toAyah: Int) -> Unit)? = null

    /** The loupe: a magnified window on the page that follows the finger while it is held. */
    private var loupeBitmap: Bitmap? = null
    private var loupeX = 0f
    private var loupeY = 0f
    private var loupeOn = false
    private val loupePaint = android.graphics.Paint(android.graphics.Paint.FILTER_BITMAP_FLAG)
    var onPageTap: (() -> Unit)? = null
    var onPageDoubleTap: (() -> Unit)? = null

    /** SPEC: a long press on the page shares it as an image. */
    var onPageLongPress: (() -> Unit)? = null

    private val body = TextView(context).apply {
        layoutParams = LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT)
        gravity = Gravity.CENTER_HORIZONTAL
        textDirection = View.TEXT_DIRECTION_RTL
        setPadding(dp(18f), dp(44f), dp(18f), dp(96f))
        breakStrategy = Layout.BREAK_STRATEGY_SIMPLE
        hyphenationFrequency = Layout.HYPHENATION_FREQUENCY_NONE
        letterSpacing = 0f
        if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.O) {
            justificationMode = Layout.JUSTIFICATION_MODE_NONE
        }
    }

    private val number = TextView(context).apply {
        layoutParams = LayoutParams(
            LayoutParams.WRAP_CONTENT,
            LayoutParams.WRAP_CONTENT,
            Gravity.BOTTOM or Gravity.CENTER_HORIZONTAL
        )
        gravity = Gravity.CENTER
        setPadding(0, 0, 0, dp(9f))
    }

    private var page = 0
    private var paletteNight = true
    private var ink = 0
    private var gold = 0
    private var content: SpannableStringBuilder? = null
    /** The row heights of the current fit, lifted before each new one. */
    private val fitSpans = ArrayList<RowHeight>()

    private var lastFitWidth = 0
    private var lastFitHeight = 0

    init {
        addView(body)
        addView(number)
    }

    /**
     * SPEC: tajweed must not cost a rebuild per bind — a page's text is built once and kept.
     *
     * The key carries everything the text depends on, so a change of font, size, riwaya or the
     * tajweed switch makes a new entry instead of showing yesterday's colours. Six pages is more
     * than a screen of reading plus the one being turned to, and the oldest is dropped after that.
     */
    private object PageTextCache {
        private const val MAX = 6
        private val entries = LinkedHashMap<String, android.text.SpannableStringBuilder>(16, 0.75f, true)

        fun key(context: Context, page: Int, night: Boolean): String = listOf(
            page,
            night,
            Prefs.tajweed,
            Prefs.quranFontFamily,
            Prefs.quranTextScale,
            Prefs.quranRiwaya,
            // SPEC: the translation is drawn into the page text, so the switch and the chosen
            // language belong in the key - otherwise turning it on shows a cached page.
            Prefs.translationOn,
            com.gprayer.app.core.TranslationRepository.current(context)?.code.orEmpty()
        ).joinToString("|")

        @Synchronized
        fun get(context: Context, page: Int, night: Boolean): android.text.SpannableStringBuilder? =
            entries[key(context, page, night)]

        @Synchronized
        fun put(context: Context, page: Int, night: Boolean, text: android.text.SpannableStringBuilder) {
            entries[key(context, page, night)] = text
            while (entries.size > MAX) {
                val oldest = entries.keys.firstOrNull() ?: break
                entries.remove(oldest)
            }
        }

        @Synchronized
        fun clear() = entries.clear()
    }

    /** A fresh, editable copy: spans are per view, the built text is shared. */
    private fun pageText(context: Context, page: Int): android.text.SpannableStringBuilder {
        val cached = PageTextCache.get(context, page, paletteNight)
        if (cached != null) return android.text.SpannableStringBuilder(cached)
        val built = build(context, page)
        PageTextCache.put(context, page, paletteNight, android.text.SpannableStringBuilder(built))
        return built
    }

    fun setPage(context: Context, page: Int, palette: Palette) {
        // The page reads the reader's size and font settings, so prefs must be up first.
        Prefs.init(context)
        this.page = page
        paletteNight = palette.night
        ink = if (palette.night) 0xFFF1E6CE.toInt() else 0xFF2B2118.toInt()
        gold = if (palette.night) 0xFFE0BC77.toInt() else 0xFF8A6321.toInt()
        // SPEC: design v19 §3 — the page is the screen: no frame, no separate paper colour.
        setBackgroundColor(android.graphics.Color.TRANSPARENT)
        body.setTextColor(ink)
        body.typeface = Fonts.mushaf(context)
        body.setTextSize(TypedValue.COMPLEX_UNIT_SP, 16f)
        body.setLineSpacing(dp(9f).toFloat(), LINE_MULTIPLIER)
        number.setTextColor(gold)
        number.typeface = Fonts.bold(context)
        number.textSize = 11f
        number.text = Digits.of(page)
        // SPEC: the page number lives in the top bar with the surah and the juz; drawn again at
        // the foot of the page it sat under the tool bar and read as a stray vertical stroke.
        number.visibility = View.GONE
        content = pageText(context, page)
        // The old page's marks die with the old text; the new page starts unmarked.
        heardSpans.clear()
        highlight = null
        // SPANNABLE keeps the builder live, so the verse tint can be added and lifted later
        // without rebuilding the page (setText alone hands the view a frozen SpannedString).
        body.setText(content, TextView.BufferType.SPANNABLE)
        body.setOnTouchListener { _, event ->
            when (event.actionMasked) {
                android.view.MotionEvent.ACTION_DOWN -> {
                    downX = event.x
                    downY = event.y
                }
                android.view.MotionEvent.ACTION_MOVE -> {
                    if (loupeOn) {
                        loupeX = event.x
                        loupeY = event.y
                        invalidate()
                    }
                    // SPEC: once a verse is held, dragging extends the selection over the verses
                    // the finger passes, and the bar acts on the whole range.
                    val start = anchor
                    if (start != null) {
                        val span = verseAt(body.getOffsetForPosition(event.x, event.y))
                        if (span != null && span.surah == start.first && span.ayah != start.second) {
                            val from = minOf(start.second, span.ayah)
                            val to = maxOf(start.second, span.ayah)
                            selectRange(start.first, from, to)
                            onAyahRangeChanged?.invoke(start.first, from, to)
                        }
                    }
                }
                android.view.MotionEvent.ACTION_UP,
                android.view.MotionEvent.ACTION_CANCEL -> {
                    anchor = null
                    stopLoupe()
                }
            }
            false
        }
        body.setOnLongClickListener {
            val span = verseAt(body.getOffsetForPosition(downX, downY))
            if (Prefs.loupe) {
                startLoupe(downX, downY)
                return@setOnLongClickListener true
            }
            if (span != null) {
                anchor = span.surah to span.ayah
                onAyahLongPress?.invoke(span.surah, span.ayah)
                true
            } else {
                false
            }
        }
        lastFitWidth = 0
        lastFitHeight = 0
        fit()
    }

    /** Takes a copy of the page once, so the loupe magnifies what is really drawn. */
    private fun startLoupe(x: Float, y: Float) {
        val bitmap = Bitmap.createBitmap(width.coerceAtLeast(1), height.coerceAtLeast(1), Bitmap.Config.ARGB_8888)
        draw(Canvas(bitmap))
        loupeBitmap = bitmap
        loupeX = x
        loupeY = y
        loupeOn = true
        invalidate()
    }

    private fun stopLoupe() {
        if (!loupeOn) return
        loupeOn = false
        loupeBitmap = null
        invalidate()
    }

    /** SPEC: 2x, a rounded window over the page, above the finger so the word stays readable. */
    override fun dispatchDraw(canvas: Canvas) {
        super.dispatchDraw(canvas)
        val bitmap = loupeBitmap ?: return
        if (!loupeOn) return
        val density = resources.displayMetrics.density
        val radius = 62f * density
        val zoom = 2f
        val cx = loupeX.coerceIn(radius, width - radius)
        val cy = (loupeY - radius * 1.35f).coerceIn(radius, height - radius)
        val save = canvas.save()
        val clip = android.graphics.Path().apply {
            addCircle(cx, cy, radius, android.graphics.Path.Direction.CW)
        }
        canvas.clipPath(clip)
        val srcHalf = radius / zoom
        val src = android.graphics.Rect(
            (loupeX - srcHalf).coerceIn(0f, bitmap.width.toFloat()).toInt(),
            (loupeY - srcHalf).coerceIn(0f, bitmap.height.toFloat()).toInt(),
            (loupeX + srcHalf).coerceIn(0f, bitmap.width.toFloat()).toInt(),
            (loupeY + srcHalf).coerceIn(0f, bitmap.height.toFloat()).toInt()
        )
        val dst = android.graphics.RectF(cx - radius, cy - radius, cx + radius, cy + radius)
        canvas.drawBitmap(bitmap, src, dst, loupePaint)
        canvas.restoreToCount(save)
        val ring = android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG).apply {
            style = android.graphics.Paint.Style.STROKE
            strokeWidth = 2f * density
            color = if (paletteNight) 0xFFE0BC77.toInt() else 0xFF8A6321.toInt()
        }
        canvas.drawCircle(cx, cy, radius, ring)
    }

    /** The verse under a character offset, or null when the offset falls between verses. */
    private fun verseAt(offset: Int): VerseSpan? {
        val text = body.text as? Spanned ?: return null
        val spans = text.getSpans(0, text.length, VerseSpan::class.java)
        for (span in spans) {
            val from = text.getSpanStart(span)
            val to = text.getSpanEnd(span)
            if (offset in from until to) return span
        }
        return null
    }

    /** SPEC: a run of verses is tinted as one, from the first verse's first letter to the last. */
    fun selectRange(surah: Int, fromAyah: Int, toAyah: Int) {
        val text = body.text as? Spannable ?: return
        selectionSpan?.let { runCatching { text.removeSpan(it) } }
        selectionSpan = null
        val spans = text.getSpans(0, text.length, VerseSpan::class.java)
            .filter { it.surah == surah && it.ayah in fromAyah..toAyah }
        if (spans.isEmpty()) return
        val start = spans.minOf { text.getSpanStart(it) }
        val end = spans.maxOf { text.getSpanEnd(it) }
        val tint = android.text.style.BackgroundColorSpan(if (paletteNight) 0x33E0BC77 else 0x338A6321)
        text.setSpan(tint, start, end, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
        selectionSpan = tint
        body.setText(body.text, TextView.BufferType.SPANNABLE)
    }

    /** SPEC: the selected verse carries a quiet tint that never hides its letters. */
    fun selectVerse(surah: Int, ayah: Int) {
        val text = body.text as? Spannable ?: return
        selectionSpan?.let { runCatching { text.removeSpan(it) } }
        selectionSpan = null
        val spans = text.getSpans(0, text.length, VerseSpan::class.java)
        val span = spans.firstOrNull { it.surah == surah && it.ayah == ayah } ?: return
        val tint = android.text.style.BackgroundColorSpan(if (paletteNight) 0x33E0BC77 else 0x338A6321)
        text.setSpan(tint, text.getSpanStart(span), text.getSpanEnd(span), Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
        selectionSpan = tint
        body.setText(body.text, TextView.BufferType.SPANNABLE)
    }

    fun clearSelection() {
        val text = body.text as? Spannable ?: return
        selectionSpan?.let { runCatching { text.removeSpan(it) } }
        selectionSpan = null
        body.setText(body.text, TextView.BufferType.SPANNABLE)
    }

    override fun onLayout(changed: Boolean, left: Int, top: Int, right: Int, bottom: Int) {
        super.onLayout(changed, left, top, right, bottom)
        fit()
    }

    /** The largest size at which this page's own verses still fill, and not overflow, the sheet. */
    /**
     * SPEC: the fit is measured once per page and box. Fourteen layouts to find the size is
     * fine the first time a page is seen and wasteful on every turn back to it.
     */
    private object FitCache {
        private const val MAX = 8
        private val entries = LinkedHashMap<String, Float>(16, 0.75f, true)

        fun key(page: Int, width: Int, height: Int, scale: Float, font: String): String =
            "$page|$width|$height|$scale|$font"

        @Synchronized
        fun get(key: String): Float? = entries[key]

        @Synchronized
        fun put(key: String, value: Float) {
            entries[key] = value
            while (entries.size > MAX) {
                val oldest = entries.keys.firstOrNull() ?: break
                entries.remove(oldest)
            }
        }
    }

    private fun fit() {
        val text = content ?: return
        val width = body.width - body.paddingLeft - body.paddingRight
        val height = body.height - body.paddingTop - body.paddingBottom
        if (width <= 0 || height <= 0) return
        if (width == lastFitWidth && height == lastFitHeight) return
        // SPEC: the print fixes how many lines a page carries, so the sheet is divided by that
        // number: every line takes the same band and the last one reaches the bottom edge.
        val printed = com.gprayer.app.core.MushafLines.of(context, page)
        if (printed != null && printed.isNotEmpty()) {
            lastFitWidth = width
            lastFitHeight = height
            fitPrinted(printed, width, height)
            return
        }
        lastFitWidth = width
        lastFitHeight = height
        val cacheKey = FitCache.key(page, width, height, Prefs.quranTextScale, Prefs.quranFontFamily)
        val known = FitCache.get(cacheKey)
        if (known != null) {
            applyFit(known)
            return
        }
        val paint = TextPaint(body.paint)
        val scaled = resources.displayMetrics.scaledDensity
        var low = 7f
        var high = 42f
        var best = low
        repeat(14) {
            val mid = (low + high) / 2f
            paint.textSize = mid * scaled
            if (measure(text, paint, width, dp(9f).toFloat()).height <= height) {
                best = mid
                low = mid
            } else {
                high = mid
            }
        }
        FitCache.put(cacheKey, best)
        applyFit(best)
    }

    /**
     * SPEC: the printed page fills the sheet. The band each line gets is the height divided by
     * the print's own line count; the face is the largest that keeps every printed line whole,
     * so a line is never wrapped and no space is left at the foot of the page.
     */
    private fun fitPrinted(
        lines: List<com.gprayer.app.core.MushafLines.Line>,
        width: Int,
        height: Int
    ) {
        val scaled = resources.displayMetrics.scaledDensity
        val text = content
        // SPEC: with the translation on, the sheet carries an extra row under each verse it
        // belongs to. The rows are counted from the layout the page will really draw - not from
        // the printed grid, which always says fifteen - so the page reaches the bottom edge and
        // a translation row never floats a whole line away from its own verse.
        val marks = if (text == null) emptyArray<TranslationMark>()
        else text.getSpans(0, text.length, TranslationMark::class.java)
        var size = (height.toFloat() / (lines.size + marks.size * TRANSLATION_BAND)) /
            (scaled * 1.35f) * Prefs.quranTextScale
        var arabicRows = lines.size
        var translationRows = marks.size
        if (text != null) {
            // SPEC: the size is proved by the layout itself - the page is measured as it will be
            // drawn, and shrunk until the print's own line breaks are the only breaks there are.
            val paint = TextPaint(body.paint)
            var guard = 0
            var probe: StaticLayout
            while (true) {
                paint.textSize = size * scaled
                probe = StaticLayout.Builder.obtain(text, 0, text.length, paint, width)
                    .setLineSpacing(0f, 1f)
                    .setAlignment(Layout.Alignment.ALIGN_CENTER)
                    .setBreakStrategy(Layout.BREAK_STRATEGY_SIMPLE)
                    .setHyphenationFrequency(Layout.HYPHENATION_FREQUENCY_NONE)
                    .build()
                if (probe.lineCount <= lines.size + marks.size) break
                if (guard++ > 20 || size <= 5f) break
                size *= 0.96f
            }
            translationRows = 0
            for (row in 0 until probe.lineCount) {
                val from = probe.getLineStart(row)
                val to = probe.getLineEnd(row)
                if (marks.any { text.getSpanStart(it) < to && text.getSpanEnd(it) > from }) translationRows++
            }
            arabicRows = (probe.lineCount - translationRows).coerceAtLeast(1)
        }
        val band = height.toFloat() / (arabicRows + translationRows * TRANSLATION_BAND)
        body.setTextSize(TypedValue.COMPLEX_UNIT_SP, size)
        // SPEC: an Arabic line takes a full band, so the printed page still reaches the bottom
        // edge. A translation row is given a short height of its own ON TOP of the line spacing
        // every line carries, which is what keeps it tight against the verse above it instead of
        // floating a whole line away.
        val fm = body.paint.fontMetrics
        val extra = (band - (fm.descent - fm.ascent)).coerceAtLeast(0f)
        body.setLineSpacing(extra, 1f)
        if (text != null) {
            for (span in fitSpans) text.removeSpan(span)
            fitSpans.clear()
            val rowPx = (band * TRANSLATION_BAND - extra).coerceAtLeast(0f)
            for (mark in text.getSpans(0, text.length, TranslationMark::class.java)) {
                val row = RowHeight(rowPx)
                text.setSpan(row, text.getSpanStart(mark), text.getSpanEnd(mark), Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
                fitSpans.add(row)
            }
        }
    }

    /** Puts a known size on the page: the same steps the search ends with, without the search. */
    private fun applyFit(best: Float) {
        val text = content ?: return
        val width = body.width - body.paddingLeft - body.paddingRight
        val height = body.height - body.paddingTop - body.paddingBottom
        if (width <= 0 || height <= 0) return
        val paint = TextPaint(body.paint)
        val scaled = resources.displayMetrics.scaledDensity
        // SPEC: reader v19 — the page fills by default; the sheet's size control scales it.
        val scale = Prefs.quranTextScale
        paint.textSize = best * scale * scaled
        val probe = measure(text, paint, width, dp(9f).toFloat())
        // Whatever room is left over is shared between the lines, so the page's own verses
        // fill the sheet the way the printed page does instead of stopping half way down.
        val lines = probe.lineCount.coerceAtLeast(1)
        val slack = (height - probe.height).coerceAtLeast(0)
        // SPEC: the page fills the sheet - the leftover room is spread over every gap between the
        // lines, so a short page such as the Fatiha reaches the bottom the way the print does.
        val extra = dp(9f) + if (lines > 1) (slack / (lines - 1)).coerceIn(0, dp(34f)) else 0
        body.setTextSize(TypedValue.COMPLEX_UNIT_SP, best * scale)
        body.setLineSpacing(extra.toFloat(), LINE_MULTIPLIER)
    }

    private fun measure(text: CharSequence, paint: TextPaint, width: Int, extra: Float): StaticLayout =
        StaticLayout.Builder.obtain(text, 0, text.length, paint, width)
            .setLineSpacing(extra, LINE_MULTIPLIER)
            .setAlignment(Layout.Alignment.ALIGN_CENTER)
            .setBreakStrategy(Layout.BREAK_STRATEGY_SIMPLE)
            .setHyphenationFrequency(Layout.HYPHENATION_FREQUENCY_NONE)
            .setJustificationMode(Layout.JUSTIFICATION_MODE_NONE)
            .setIncludePad(true)
            .build()

    /** The page as text: bands, basmalas and verses, exactly the verses the page holds. */
    private fun build(context: Context, page: Int): SpannableStringBuilder {
        val printed = com.gprayer.app.core.MushafLines.of(context, page)
        if (printed != null) return buildPrinted(context, printed)
        val out = SpannableStringBuilder()
        val range = QuranPages.rangeOf(context, page) ?: return out
        val firstSurah = range.first.first
        val firstAyah = range.first.second
        val lastSurah = range.second.first
        val lastAyah = range.second.second
        for (s in firstSurah..lastSurah) {
            val verses = try {
                QuranDisplay.surah(context, s)
            } catch (e: Exception) {
                emptyList()
            }
            if (verses.isEmpty()) continue
            var from = if (s == firstSurah) firstAyah else 1
            val to = if (s == lastSurah) lastAyah.coerceAtMost(verses.size) else verses.size
            if (from > to) continue
            if (from == 1) {
                band(out, context, s)
                out.append("\n")
                if (s != 9) {
                    val start = out.length
                    out.append(BASMALA)
                    out.setSpan(ForegroundColorSpan(gold), start, out.length, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
                    out.setSpan(RelativeSizeSpan(0.86f), start, out.length, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
                    out.setSpan(
                        AlignmentSpan.Standard(Layout.Alignment.ALIGN_CENTER),
                        start, out.length, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE
                    )
                    // SPEC: in al-Fatiha the basmala is verse one. Drawing it here — styled like
                    // every other surah's, and carrying the verse's own span — keeps the display
                    // consistent, the numbering at 7 and the verse still tappable, with no copy
                    // of it left in the text below.
                    if (s == 1) {
                        out.setSpan(VerseSpan(1, 1, ink, { s, a -> onAyahClick?.invoke(s, a) }), start, out.length, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
                        if (from < 2) from = 2
                    }
                    out.append("\n")
                }
            }
            val paragraph = out.length
            // SPEC: the page is the mushaf, in Arabic, always. A translation is never drawn in
            // place of the verse: the reader's language decides the app's own words, never the
            // Quran's. The old branch swapped the Arabic for an English translation whenever the
            // stored language was anything but "ar" - including when it was never set at all,
            // which is how a fresh install opened the Quran tab on an English page.
            for (n in from..to) {
                val text = QuranDisplay.stripBasmala(context, s, n, verses[n - 1])
                val verseStart = out.length
                out.append(text)
                // The mark belongs to the verse's last word: the word joiner keeps a line
                // from ever starting with it.
                out.append("\u2060\u200F\u06DD")
                val markStart = out.length - 3
                out.append(Digits.of(n))
                out.setSpan(RelativeSizeSpan(0.88f), markStart, out.length, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
                // SPEC: the ayah marker — a 6x6 diamond for the verses that have an occasion.
                if (TafsirPack.hasAsbab(context, s, n)) {
                    val diamondStart = out.length
                    out.append("\u2009")
                    out.setSpan(DiamondSpan(resources.displayMetrics.density, gold), diamondStart, out.length, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
                }
                out.setSpan(VerseSpan(s, n, ink, { vs, va -> onAyahClick?.invoke(vs, va) }), verseStart, out.length, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
                // SPEC: tajweed — the colour goes on the documented focus range only, over the
                // verse's own text. It is added after the verse span because that span paints
                // the verse in the page's ink and would otherwise cover the rule colour.
                // The rules are colours on Arabic letters; a translation has none to colour.
                if (Prefs.tajweed) colorTajweed(context, out, s, n, text, verseStart)
                out.append(" ")
            }
            out.setSpan(
                AlignmentSpan.Standard(Layout.Alignment.ALIGN_CENTER),
                paragraph, out.length, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE
            )
            out.append("\n")
        }
        return out
    }

    /**
     * SPEC: the page is the print's own page - the same fifteen lines, in the same order, each
     * line holding the verses the KFGQPC page holds. A line is never re-wrapped by the device.
     */
    private fun buildPrinted(
        context: Context,
        lines: List<com.gprayer.app.core.MushafLines.Line>
    ): SpannableStringBuilder {
        val out = SpannableStringBuilder()
        // SPEC: a verse the reader wrote a note on carries a small mark, so the note is findable.
        val noted = com.gprayer.app.core.AyahNotes.all(context).map { it.surah to it.ayah }.toSet()
        for (line in lines) {
            val paragraph = out.length
            when (line.kind) {
                'h' -> {
                    val start = out.length
                    // SPEC: the printed header already carries its own «سورة», so the band's
                    // prefix is only added to a bare name - never doubled.
                    val name = line.segments.firstOrNull()?.second.orEmpty().trim()
                    val bandText = if (name.contains("سورة")) {
                        name.replaceFirst("سورة", "سُورَةُ")
                    } else {
                        context.getString(R.string.surah_band, name)
                    }
                    out.append(bandText)
                    out.setSpan(ForegroundColorSpan(gold), start, out.length, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
                    out.setSpan(RelativeSizeSpan(0.7f), start, out.length, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
                }
                'b' -> {
                    val start = out.length
                    out.append(line.segments.firstOrNull()?.second.orEmpty())
                    out.setSpan(ForegroundColorSpan(gold), start, out.length, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
                    out.setSpan(RelativeSizeSpan(0.86f), start, out.length, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
                }
                else -> {
                    val endedHere = ArrayList<Pair<Int, Int>>()
                    for ((verse, text, endText) in line.segments) {
                        val parts = verse.split(":")
                        val s = parts.getOrNull(0)?.toIntOrNull() ?: 0
                        val n = parts.getOrNull(1)?.toIntOrNull() ?: 0
                        val verseStart = out.length
                        out.append(text)
                        if (endText.isNotEmpty()) {
                            // SPEC: the verse number sits in the print's own end-of-ayah mark,
                            // glued to the verse's last word so a line never starts with it.
                            out.append("\u2060\u200F\u06DD")
                            out.append(endText)
                        }
                        if (noted.contains(s to n)) {
                            val markStart = out.length
                            out.append("\u2009•")
                            out.setSpan(
                                ForegroundColorSpan(gold), markStart, out.length,
                                Spanned.SPAN_EXCLUSIVE_EXCLUSIVE
                            )
                        }
                        if (s > 0 && n > 0) {
                            out.setSpan(
                                VerseSpan(s, n, ink) { vs, va -> onAyahClick?.invoke(vs, va) },
                                verseStart, out.length, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE
                            )
                            if (Prefs.tajweed) colorTajweed(context, out, s, n, text, verseStart)
                        }
                        if (s > 0 && n > 0 && endText.isNotEmpty()) endedHere.add(s to n)
                        out.append(" ")
                    }
                    // SPEC: the translation sits under the line where its verse ends - small,
                    // muted and never in place of the Arabic. A verse split across two lines is
                    // translated once, under the line it finishes on.
                    if (Prefs.translationOn && endedHere.isNotEmpty()) appendTranslation(context, out, endedHere)
                }
            }
            out.setSpan(
                AlignmentSpan.Standard(Layout.Alignment.ALIGN_CENTER),
                paragraph, out.length, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE
            )
            if (line !== lines.last()) out.append("\n")
        }
        return out
    }

    /** Appends the translation of these verses under the line, in the page's own ink palette. */
    private fun appendTranslation(
        context: Context,
        out: SpannableStringBuilder,
        verses: List<Pair<Int, Int>>
    ) {
        val muted = if (paletteNight) 0xFFBCAC90.toInt() else 0xFF6E5E48.toInt()
        for ((surah, ayah) in verses) {
            val words = try {
                com.gprayer.app.core.TranslationRepository.ayah(context, surah, ayah)
            } catch (e: Exception) {
                ""
            }
            if (words.isBlank()) continue
            out.append("\n")
            val start = out.length
            // SPEC: the page is a right-to-left paragraph; a Latin translation inside it gets
            // an LTR isolate, or its commas and brackets jump to the wrong end of the line.
            out.append("\u2066").append(words).append("\u2069")
            out.setSpan(RelativeSizeSpan(0.5f), start, out.length, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
            out.setSpan(TranslationMark(), start, out.length, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
            out.setSpan(ForegroundColorSpan(muted), start, out.length, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
            out.setSpan(
                AlignmentSpan.Standard(Layout.Alignment.ALIGN_OPPOSITE),
                start, out.length, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE
            )
        }
    }

    /**
     * Colours the annotated ranges of one verse. Positions in the pack are code points and
     * its `end` is exclusive; they are mapped onto the very string that was appended, so a
     * span can never shift the text.
     */
    private fun colorTajweed(
        context: Context,
        out: SpannableStringBuilder,
        surah: Int,
        ayah: Int,
        text: String,
        verseStart: Int
    ) {
        val pack = com.gprayer.app.core.TajweedPack.forContext(context) ?: return
        val spans = try {
            pack.spans(surah, ayah)
        } catch (e: Exception) {
            return
        }
        if (spans.isEmpty()) return
        // Code point index -> char index in this exact string.
        val points = text.codePointCount(0, text.length)
        val charOf = IntArray(points + 1)
        var cp = 0
        var ch = 0
        while (ch < text.length) {
            charOf[cp++] = ch
            ch += Character.charCount(text.codePointAt(ch))
        }
        charOf[points] = text.length
        for (span in spans) {
            val category = com.gprayer.app.core.TajweedColors.categoryOf(context, span.ruleId)
            if (category == com.gprayer.app.core.TajweedColors.NONE) continue
            val color = com.gprayer.app.core.TajweedColors.colorFor(category, paletteNight) ?: continue
            val from = if (span.focusEnd > span.focusStart) span.focusStart else span.start
            val to = if (span.focusEnd > span.focusStart) span.focusEnd else span.end
            if (from < 0 || to > points || to <= from) continue
            out.setSpan(
                ForegroundColorSpan(color),
                verseStart + charOf[from],
                verseStart + charOf[to],
                Spanned.SPAN_EXCLUSIVE_EXCLUSIVE
            )
        }
    }

    private fun band(out: SpannableStringBuilder, context: Context, surah: Int) {
        val start = out.length
        out.append(context.getString(R.string.surah_band, QuranMeta.name(surah)))
        out.setSpan(ForegroundColorSpan(gold), start, out.length, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
        out.setSpan(RelativeSizeSpan(0.68f), start, out.length, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
        out.setSpan(
            AlignmentSpan.Standard(Layout.Alignment.ALIGN_CENTER),
            start, out.length, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE
        )
    }

    /** SPEC: the ayah marker — a small diamond after the number, only where a sabab exists. */
    /**
     * SPEC: the marks on the page are plain classes, not inner ones. An inner span holds the
     * view and through it the activity, so a cached page kept a closed screen alive, and a tap
     * on a verse after that screen closed ran a callback into a dead view.
     */
    private class DiamondSpan(private val density: Float, private val gold: Int) : ReplacementSpan() {
        private val path = android.graphics.Path()
        private val paint = Paint(Paint.ANTI_ALIAS_FLAG)
        private fun dp(value: Float): Int = (value * density).toInt()

        override fun getSize(
            paint: Paint,
            text: CharSequence,
            start: Int,
            end: Int,
            fm: Paint.FontMetricsInt?
        ): Int = dp(9f)

        override fun draw(
            canvas: Canvas,
            text: CharSequence,
            start: Int,
            end: Int,
            x: Float,
            top: Int,
            y: Int,
            bottom: Int,
            paint: Paint
        ) {
            val size = dp(6f)
            val cx = x + size / 2f + dp(1f)
            val cy = y - (y - top) * 0.45f
            path.reset()
            path.moveTo(cx, cy - size / 2f)
            path.lineTo(cx + size / 2f, cy)
            path.lineTo(cx, cy + size / 2f)
            path.lineTo(cx - size / 2f, cy)
            path.close()
            this.paint.color = (gold and 0x00FFFFFF) or 0xD9000000.toInt()
            this.paint.style = Paint.Style.FILL
            canvas.drawPath(path, this.paint)
        }
    }

    /** The framed strip the printed page puts its surah name in, drawn behind that line. */
    private class BandSpan(private val density: Float, private val gold: Int) : LineBackgroundSpan {
        private fun dp(value: Float): Int = (value * density).toInt()
        private val stroke = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            strokeWidth = density
        }
        private val fill = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL }

        override fun drawBackground(
            canvas: Canvas,
            paint: Paint,
            left: Int,
            right: Int,
            top: Int,
            baseline: Int,
            bottom: Int,
            text: CharSequence,
            start: Int,
            end: Int,
            lineNumber: Int
        ) {
            // A slim strip inside the line the band occupies, as the printed page draws it.
            val inset = dp(1f).toFloat()
            val trim = ((bottom - top) * 0.30f).coerceAtLeast(dp(2f).toFloat())
            val rect = RectF(left + inset, top + trim, right - inset, bottom - trim)
            fill.color = (gold and 0x00FFFFFF) or 0x1F000000
            stroke.color = gold
            val radius = dp(5f).toFloat()
            canvas.drawRoundRect(rect, radius, radius, fill)
            canvas.drawRoundRect(rect, radius, radius, stroke)
        }
    }

    /** Marks the row a translation occupies, so the fit can give that row its own height. */
    class TranslationMark : android.text.style.CharacterStyle() {
        override fun updateDrawState(tp: TextPaint) {}
    }

    /**
     * An exact height for one row. A translation row is half a page line, so it sits tight
     * under the verse it belongs to instead of floating a full line below it.
     */
    private class RowHeight(private val heightPx: Float) : android.text.style.LineHeightSpan.WithDensity {
        private fun apply(fm: Paint.FontMetricsInt, need: Int) {
            if (need <= 0) return
            fm.ascent = -(need * 3 / 4)
            fm.descent = need - need * 3 / 4
        }

        override fun chooseHeight(
            text: CharSequence, start: Int, end: Int, spanstartv: Int, v: Int,
            fm: Paint.FontMetricsInt, paint: TextPaint
        ) = apply(fm, (heightPx * paint.density).toInt())

        override fun chooseHeight(
            text: CharSequence, start: Int, end: Int, spanstartv: Int, v: Int,
            fm: Paint.FontMetricsInt
        ) = apply(fm, heightPx.toInt())
    }

    private class VerseSpan(
        val surah: Int,
        val ayah: Int,
        private val ink: Int,
        private val onTap: (Int, Int) -> Unit
    ) : ClickableSpan() {
        override fun onClick(widget: View) {
            onTap(surah, ayah)
        }

        override fun updateDrawState(ds: TextPaint) {
            ds.color = ink
            ds.isUnderlineText = false
        }
    }

    private val gestures = GestureDetector(context, object : GestureDetector.SimpleOnGestureListener() {
        override fun onSingleTapConfirmed(e: MotionEvent): Boolean {
            val span = verseAt(e.x, e.y)
            if (span != null) onAyahClick?.invoke(span.surah, span.ayah) else onPageTap?.invoke()
            return true
        }

        override fun onDoubleTap(e: MotionEvent): Boolean {
            onPageDoubleTap?.invoke()
            return true
        }

        override fun onLongPress(e: MotionEvent) {
            onPageLongPress?.invoke()
        }
    })

    /** The verse under a point, from the page's own layout line and offset. */
    private fun verseAt(x: Float, y: Float): VerseSpan? {
        val layout = body.layout ?: return null
        if (layout.lineCount == 0) return null
        // The layout is drawn inside the body's padding, so a finger position only maps to a
        // line after the compound padding is taken off - otherwise the page reads one line low.
        val localX = x - body.left - body.compoundPaddingLeft
        val localY = y - body.top - body.extendedPaddingTop
        if (localY < 0f || localY > layout.height) return null
        val text = body.text as? Spanned ?: return null
        val line = layout.getLineForVertical(localY.toInt())
        val offset = layout.getOffsetForHorizontal(line, localX)
            .coerceIn(0, (text.length - 1).coerceAtLeast(0))
        return text.getSpans(offset, offset, VerseSpan::class.java).firstOrNull()
    }

    override fun onTouchEvent(event: MotionEvent): Boolean {
        gestures.onTouchEvent(event)
        // A view that answers false on DOWN never sees the UP: the detector then never fires
        // and the page reads as dead to the finger. Consume the stream here; a real drag still
        // reaches the pager or the list, because they intercept on MOVE and send us a CANCEL.
        return true
    }

    private var highlight: android.text.style.BackgroundColorSpan? = null
    private val heardSpans = ArrayList<android.text.style.BackgroundColorSpan>()

    /**
     * SPEC: a tap must feel like a tap. The verse under the finger is washed with a light tint
     * while its sheet is open — a background, not a change of letter colour, so it never fights
     * the tajweed colours, and it is lifted as soon as the sheet closes or another verse is hit.
     */
    fun highlightVerse(surah: Int, ayah: Int, color: Int) {
        val text = (content ?: body.text) as? android.text.Spannable ?: return
        clearHighlight()
        val spans = text.getSpans(0, text.length, VerseSpan::class.java)
        val target = spans.firstOrNull { it.surah == surah && it.ayah == ayah } ?: return
        val start = text.getSpanStart(target)
        val end = text.getSpanEnd(target)
        if (start < 0 || end <= start) return
        val span = android.text.style.BackgroundColorSpan(color)
        text.setSpan(span, start, end, android.text.Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
        highlight = span
        body.invalidate()
    }

    fun clearHighlight() {
        val text = (content ?: body.text) as? android.text.Spannable ?: return
        highlight?.let { text.removeSpan(it) }
        highlight = null
        body.invalidate()
    }

    /** The first verse actually set on this page, for tests that need a verse that exists here. */
    internal fun firstVerseOnPage(): Pair<Int, Int>? {
        val text = content ?: return null
        val span = text.getSpans(0, text.length, VerseSpan::class.java).firstOrNull() ?: return null
        return span.surah to span.ayah
    }

    /** True when this page holds that verse, so the recitation can paint the right page only. */
    internal fun holdsVerse(surah: Int, ayah: Int): Boolean {
        val text = (content ?: body.text) as? android.text.Spannable ?: return false
        return text.getSpans(0, text.length, VerseSpan::class.java).any { it.surah == surah && it.ayah == ayah }
    }

    /**
     * SPEC: listening — a verse whose own slice reached its end is marked as heard. The mark is a
     * quieter wash than the one that follows the sound, so it stays after the recitation moves on.
     */
    fun markListened(surah: Int, ayah: Int, color: Int) {
        val text = (content ?: body.text) as? android.text.Spannable ?: return
        val target = text.getSpans(0, text.length, VerseSpan::class.java)
            .firstOrNull { it.surah == surah && it.ayah == ayah } ?: return
        val start = text.getSpanStart(target)
        val end = text.getSpanEnd(target)
        if (start < 0 || end <= start) return
        val already = text.getSpans(start, end, android.text.style.BackgroundColorSpan::class.java)
            .firstOrNull { heardSpans.contains(it) }
        if (already != null) return
        val span = android.text.style.BackgroundColorSpan(color)
        text.setSpan(span, start, end, android.text.Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
        heardSpans.add(span)
        body.invalidate()
    }

    /** Lifts every heard mark from this page. */
    fun clearListened() {
        val text = (content ?: body.text) as? android.text.Spannable ?: return
        for (span in heardSpans) text.removeSpan(span)
        heardSpans.clear()
        body.invalidate()
    }

    /** The page's own text, for tests that check what was painted on it. */
    internal fun pageText(): CharSequence? = content

    /** The verse under a point in this view's coordinates, for the touch test. */
    internal fun verseUnder(x: Float, y: Float): Pair<Int, Int>? =
        verseAt(x, y)?.let { it.surah to it.ayah }

    private fun dp(value: Float): Int = (value * resources.displayMetrics.density).toInt()

    private companion object {
        /** A translation row takes this share of a printed line. */
        const val TRANSLATION_BAND = 0.3f

        const val BASMALA = "بِسْمِ اللَّهِ الرَّحْمَٰنِ الرَّحِيمِ"
        const val LINE_MULTIPLIER = 1.12f
    }
}
