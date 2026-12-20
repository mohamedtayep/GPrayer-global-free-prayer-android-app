package com.gprayer.app.ui.views

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.RectF
import android.text.TextPaint
import android.util.AttributeSet
import android.view.MotionEvent
import android.view.View
import com.gprayer.app.core.Palette
import com.gprayer.app.core.QcfFonts
import com.gprayer.app.core.QcfGlyphs

/**
 * SPEC: the user's decision (20 Dec) - the page is drawn with its own QCF V2 font: every word is
 * one glyph of that font, placed on the printed line the glyph table names, right to left, each
 * line filled edge to edge. Nothing here flows text.
 *
 * Under the drawing sits the Unicode layer: the same words in the same places, so a finger, a
 * copy, a search or a screen reader finds what the page carries. Every word's box is measured
 * from the glyph that was drawn, so the layer cannot drift from the ink.
 *
 * A page with no font or no glyph table draws nothing: [isReady] answers false and the reader
 * shows the Unicode page. The wrong letters are never a fallback.
 */
class QcfPageView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null
) : View(context, attrs) {

    var onPageTap: (() -> Unit)? = null
    var onAyahClick: ((surah: Int, ayah: Int) -> Unit)? = null
    var onAyahLongPress: ((surah: Int, ayah: Int) -> Unit)? = null
    var onSelectionChanged: (() -> Unit)? = null

    private var palette: Palette = Palette.of(context)
    private var page = 1
    private var ready = false

    private val glyphs = ArrayList<String>()
    private val texts = ArrayList<String>()
    private val wordLine = ArrayList<Int>()
    private val markers = ArrayList<Boolean>()
    private val wordSurah = ArrayList<Int>()
    private val wordAyah = ArrayList<Int>()
    private val boxes = ArrayList<RectF>()
    private var lines = 15

    private val ink = Paint(Paint.ANTI_ALIAS_FLAG).apply { isSubpixelText = true }
    private val wash = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL }
    private val frame = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE }

    private val sheet = RectF()
    private var lineHeight = 0f
    private var textTop = 0f
    private var textRight = 0f
    private var textLeft = 0f
    private val footRect = RectF()

    /** The reader's own controls under the page: the sheet stops above them. */
    var bottomInsetPx: Int = 0

    /**
     * SPEC: the tajweed colours never go on the page's own font - one glyph there is a whole
     * word, so a rule inside a word cannot be coloured. With tajweed on, each printed line is set
     * as that line's Unicode words, coloured, and stretched to the page's own width line by line
     * inside its own strip, so the print's line breaks stay exactly where the page puts them.
     */
    private var tajweed = false
    private val lineLayouts = ArrayList<android.text.StaticLayout?>()
    private val lineNumbers = ArrayList<Int>()
    private var header = Paint(Paint.ANTI_ALIAS_FLAG)
    private var surahLabel = ""
    private var headStrip = 0f
    private var surahStartLine = -1
    private var firstUsedLine = 1
    private val cartouche = RectF()
    /** The thirty juz by name, vowelled, as the print's own band sets them. */
    private val JUZ_WORDS = listOf(
        "الْأَوَّلُ", "الثَّانِي", "الثَّالِثُ", "الرَّابِعُ", "الْخَامِسُ", "السَّادِسُ",
        "السَّابِعُ", "الثَّامِنُ", "التَّاسِعُ", "الْعَاشِرُ", "الْحَادِيَ عَشَرَ",
        "الثَّانِيَ عَشَرَ", "الثَّالِثَ عَشَرَ", "الرَّابِعَ عَشَرَ", "الْخَامِسَ عَشَرَ",
        "السَّادِسَ عَشَرَ", "السَّابِعَ عَشَرَ", "الثَّامِنَ عَشَرَ", "التَّاسِعَ عَشَرَ",
        "الْعِشْرُونَ", "الْحَادِي وَالْعِشْرُونَ", "الثَّانِي وَالْعِشْرُونَ",
        "الثَّالِثُ وَالْعِشْرُونَ", "الرَّابِعُ وَالْعِشْرُونَ", "الْخَامِسُ وَالْعِشْرُونَ",
        "السَّادِسُ وَالْعِشْرُونَ", "السَّابِعُ وَالْعِشْرُونَ", "الثَّامِنُ وَالْعِشْرُونَ",
        "التَّاسِعُ وَالْعِشْرُونَ", "الثَّلَاثُونَ"
    )
    private val bandSlip = RectF()
    private val stripRect = RectF()
    private val paperRect = RectF()
    private var juzLabel = ""
    private var pageLabel = ""

    private var selecting = false
    private var anchorWord = -1
    private var lastWord = -1
    private var downAt = 0L

    fun isReady(): Boolean = ready

    /** The page's words in reading order, for search, copy and a screen reader. */
    fun pageText(): String {
        val out = StringBuilder()
        for (i in texts.indices) {
            if (markers[i] || texts[i].isEmpty()) continue
            if (out.isNotEmpty()) out.append(' ')
            out.append(texts[i])
        }
        return out.toString()
    }

    fun setPage(context: Context, page: Int, palette: Palette) {
        this.page = page
        this.palette = palette
        ready = false
        glyphs.clear(); texts.clear(); wordLine.clear(); markers.clear(); boxes.clear()
        wordSurah.clear(); wordAyah.clear()
        selecting = false; anchorWord = -1; lastWord = -1

        val table = QcfGlyphs.words(context, page)
        val face = QcfFonts.font(context, page)
        if (table == null || face == null || table.isEmpty()) {
            invalidate()
            return
        }
        for (word in table) {
            glyphs.add(word.glyph)
            texts.add(word.text)
            wordLine.add(word.line)
            markers.add(word.marker)
            wordSurah.add(word.surah)
            wordAyah.add(word.ayah)
        }
        lines = QcfGlyphs.lines(context, page)
        // A page carries a cartouche only where a surah begins on it: the first word whose surah
        // differs from the word before it. A page that continues one surah has none.
        // A surah's own first verse is ayah 1, so the first word of the page carrying ayah 1 is
        // where a surah begins: at the page's top when it opens one, further down when one starts
        // in the middle of the page. A page that only continues a surah carries no cartouche.
        surahStartLine = -1
        for (i in wordAyah.indices) {
            if (wordAyah[i] == 1) {
                surahStartLine = wordLine[i]
                break
            }
        }
        surahLabel = context.getString(
            com.gprayer.app.R.string.surah_band,
            com.gprayer.app.core.QuranMeta.name(com.gprayer.app.core.QuranPages.surahOfPage(context, page))
        )
        // SPEC (the reference): the juz is named in words, fully vowelled, not given as a digit.
        val juz = com.gprayer.app.core.QuranPages.juzOfPage(context, page)
        juzLabel = context.getString(
            com.gprayer.app.R.string.juz_word,
            JUZ_WORDS.getOrElse(juz - 1) { com.gprayer.app.core.Digits.of(juz) }
        )
        pageLabel = com.gprayer.app.core.Digits.of(page)
        ink.typeface = face
        ink.color = palette.text
        tajweed = com.gprayer.app.core.Prefs.tajweed
        wash.color = (palette.gold and 0x00FFFFFF) or 0x33000000
        frame.color = palette.stroke
        frame.strokeWidth = resources.displayMetrics.density
        ready = true
        // The coloured line layouts carry the colours they were built with, so a page that keeps
        // them across a theme change draws yesterday's ink on today's paper: they are thrown away
        // here and built again by place().
        lineLayouts.clear()
        if (width > 0 && height > 0) place()
        if (tajweed) buildTajweedLines(context)
        invalidate()
    }

    /**
     * One layout per printed line, in that line's own Unicode words with the annotated ranges
     * coloured. The line is drawn inside its own strip and stretched about its right edge, which
     * is where an Arabic line starts, so a short line grows to the left and never leaves the page.
     */
    /**
     * SPEC: the print's own mark for the end of a verse - an oval in the page's paper with the
     * ink line round it and the number small and red in the middle. Drawn by the span so it
     * travels with the line it ends, and stretched with the line like the words around it.
     */
    private class MarkSpan(
        private val density: Float,
        private val paper: Int,
        private val red: Int,
        private val digits: String
    ) : android.text.style.ReplacementSpan() {

        private val fill = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL }
        private val ring = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE }
        private val number = Paint(Paint.ANTI_ALIAS_FLAG)

        override fun getSize(paint: Paint, text: CharSequence, start: Int, end: Int, fm: Paint.FontMetricsInt?): Int {
            val d = (paint.textSize * 1.05f).toInt()
            if (fm != null) {
                if (fm.ascent > -d) fm.ascent = -d
                if (fm.descent < d) fm.descent = d
                if (fm.top > -d) fm.top = -d
                if (fm.bottom < d) fm.bottom = d
            }
            return (d * 0.85f).toInt() + (density * 2f).toInt()
        }

        override fun draw(canvas: Canvas, text: CharSequence, start: Int, end: Int, x: Float, top: Int, y: Int, bottom: Int, paint: Paint) {
            val d = paint.textSize * 0.62f
            val cx = x + d * 0.6f
            val cy = (top + bottom) / 2f
            oval.set(cx - d * 0.5f, cy - d * 0.68f, cx + d * 0.5f, cy + d * 0.68f)
            fill.color = paper
            canvas.drawOval(oval, fill)
            ring.color = red
            ring.strokeWidth = density * 0.45f
            canvas.drawOval(oval, ring)
            number.color = red
            number.typeface = paint.typeface
            number.textAlign = Paint.Align.CENTER
            number.textSize = paint.textSize * 0.30f
            val fm = number.fontMetrics
            canvas.drawText(digits, cx, cy - (fm.ascent + fm.descent) / 2f, number)
        }

        private val oval = RectF()
    }

    private fun buildTajweedLines(context: Context) {
        lineLayouts.clear()
        lineNumbers.clear()
        if (textRight - textLeft <= 0f) return
        val pack = com.gprayer.app.core.TajweedPack.forContext(context) ?: return
        val night = palette.night
        val paint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
            typeface = com.gprayer.app.core.Fonts.mushaf(context)
            color = palette.text
            // SPEC: the same weight as the page's own line, so tajweed does not thin the page.
            textSize = (lineHeight / 2.05f).coerceAtLeast(1f)
        }
        val cpOf = HashMap<Int, Int>()
        var verseSurah = -1
        var verseAyah = -1
        var cursor = 0
        for (i in texts.indices) {
            if (wordSurah[i] != verseSurah || wordAyah[i] != verseAyah) {
                verseSurah = wordSurah[i]
                verseAyah = wordAyah[i]
                cursor = 0
            }
            cpOf[i] = cursor
            cursor += texts[i].codePointCount(0, texts[i].length) + 1
        }
        val byLine = HashMap<Int, MutableList<Int>>()
        for (i in texts.indices) byLine.getOrPut(wordLine[i]) { ArrayList() }.add(i)
        val width = (textRight - textLeft).toInt().coerceAtLeast(1)
        for (line in byLine.keys.sorted()) {
            val indices = byLine[line] ?: continue
            val builder = android.text.SpannableStringBuilder()
            val starts = IntArray(indices.size)
            for ((k, i) in indices.withIndex()) {
                if (k > 0) builder.append(' ')
                starts[k] = builder.length
                builder.append(texts[i])
                // The print marks the end of a verse: the number in its oval, after its last word.
                val lastOfVerse = i == texts.size - 1 ||
                    wordSurah[i + 1] != wordSurah[i] || wordAyah[i + 1] != wordAyah[i]
                if (lastOfVerse && wordAyah[i] > 0) {
                    val markStart = builder.length
                    builder.append(com.gprayer.app.core.Digits.of(wordAyah[i]))
                    builder.setSpan(
                        MarkSpan(
                            resources.displayMetrics.density,
                            palette.bg,
                            if (palette.night) MushafFrame.NIGHT_TINT else 0xFFB03A2A.toInt(),
                            com.gprayer.app.core.Digits.of(wordAyah[i])
                        ),
                        markStart, builder.length,
                        android.text.Spanned.SPAN_EXCLUSIVE_EXCLUSIVE
                    )
                }
            }
            for ((k, i) in indices.withIndex()) {
                val spans = try {
                    pack.spans(wordSurah[i], wordAyah[i])
                } catch (e: Exception) {
                    emptyList()
                }
                if (spans.isEmpty()) continue
                val text = texts[i]
                val points = text.codePointCount(0, text.length)
                if (points <= 0) continue
                val charOf = IntArray(points + 1)
                var cp = 0
                var ch = 0
                while (ch < text.length) {
                    charOf[cp] = ch
                    cp++
                    ch += Character.charCount(text.codePointAt(ch))
                }
                charOf[points] = text.length
                val base = cpOf[i] ?: 0
                for (span in spans) {
                    val category = com.gprayer.app.core.TajweedColors.categoryOf(context, span.ruleId)
                    if (category == com.gprayer.app.core.TajweedColors.NONE) continue
                    val colour = com.gprayer.app.core.TajweedColors.colorFor(category, night) ?: continue
                    val from = if (span.focusEnd > span.focusStart) span.focusStart else span.start
                    val to = if (span.focusEnd > span.focusStart) span.focusEnd else span.end
                    val a = (from - base).coerceIn(0, points)
                    val b = (to - base).coerceIn(0, points)
                    if (b <= a) continue
                    builder.setSpan(
                        android.text.style.ForegroundColorSpan(colour),
                        starts[k] + charOf[a], starts[k] + charOf[b],
                        android.text.Spanned.SPAN_EXCLUSIVE_EXCLUSIVE
                    )
                }
            }
            val layout = android.text.StaticLayout.Builder
                .obtain(builder, 0, builder.length, paint, width)
                .setAlignment(android.text.Layout.Alignment.ALIGN_NORMAL)
                .setIncludePad(false)
                .setBreakStrategy(android.text.Layout.BREAK_STRATEGY_SIMPLE)
                .build()
            lineLayouts.add(layout)
            lineNumbers.add(line)
        }
    }

    override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) {
        super.onSizeChanged(w, h, oldw, oldh)
        if (w > 0 && h > 0) place()
    }

    /** The printed page's own proportions: side margin, head, foot and its fifteen lines. */
    private fun place() {
        val density = resources.displayMetrics.density
        val inset = 6f * density
        // The page view runs the whole screen; the head clears the reader's bar and the foot
        // clears its ribbon, so neither the frame nor the page's number is ever drawn under one.
        val head = 56f * density
        sheet.set(inset, inset + head, width - inset, height - inset - bottomInsetPx)
        // SPEC (the reference the user sent): the frame's band is a share of the page's width, and
        // the paper is what the band leaves - every word stands inside `paper`, never inside the
        // band, which is what put the text over the frame on both edges.
        val band = MushafFrame.bandOf(sheet.width())
        paperRect.set(sheet.left + band, sheet.top + band, sheet.right - band, sheet.bottom - band)
        headStrip = 0f
        textLeft = paperRect.left
        textRight = paperRect.right
        // The grid is measured on the paper: 2.0% of the page's height of air above the first
        // line and 2.7% below the last, and fifteen lines between them.
        val padTop = 0.020f * sheet.height()
        val padBottom = 0.027f * sheet.height()
        textTop = paperRect.top + padTop
        val bottom = paperRect.bottom - padBottom
        // The page's own line count, not the highest line it happens to use: page 1 carries lines
        // 2-8 of 8 and page 562 lines 3-15 of 15, and dividing by the last used line doubled the
        // pitch on page 1 and lifted 562's text off its foot.
        lineHeight = (bottom - textTop) / lines.coerceAtLeast(1)
        ink.textSize = lineHeight / 2.86f
        fitInk()
        firstUsedLine = wordLine.minOrNull()?.coerceAtLeast(1) ?: 1
        boxes.clear()
        for (i in glyphs.indices) boxes.add(RectF())
        layoutWords()
        // The line widths are only known once the page has a size, so the coloured lines are
        // built here, on every placement, not once when the page was set.
        if (tajweed) buildTajweedLines(context)
    }

    /**
     * The qcf face draws a printed line at the width the print gives it. At the page's real pitch
     * that width can pass the measure, and then a full line has nothing left to give: the words
     * run into each other, which is what page 1 showed once the pitch was right. One factor for
     * the whole page, taken from its widest line, brings the ink down until no line can overlap.
     */
    private fun fitInk() {
        val measure = textRight - textLeft
        if (measure <= 0f || glyphs.isEmpty()) return
        var widest = 0f
        var sum = 0f
        var words = 0
        var line = wordLine.firstOrNull() ?: 0
        // A line's own width includes the gap the print leaves between its words: measured on the
        // glyphs alone the ink came down too little and page 1's words still touched.
        val between = 1.6f * resources.displayMetrics.density
        for (i in glyphs.indices) {
            if (wordLine[i] != line) {
                val width = sum + between * (words - 1).coerceAtLeast(0)
                if (width > widest) widest = width
                sum = 0f
                words = 0
                line = wordLine[i]
            }
            sum += ink.measureText(glyphs[i])
            words++
        }
        val last = sum + between * (words - 1).coerceAtLeast(0)
        if (last > widest) widest = last
        if (widest > measure) {
            inkFit = measure / widest * 0.995f
            ink.textSize = ink.textSize * inkFit
        } else {
            inkFit = 1f
        }
    }

    /** Test hook: how far the page's ink had to come down so no line could overlap. */
    internal var inkFit = 1f
        private set

    /** Test hook: the widest line's share of the measure at the size the page is drawn at. */
    internal fun widestLineShare(): Float {
        val measure = textRight - textLeft
        if (measure <= 0f || glyphs.isEmpty()) return 0f
        var widest = 0f
        var sum = 0f
        var line = wordLine.firstOrNull() ?: 0
        for (i in glyphs.indices) {
            if (wordLine[i] != line) {
                if (sum > widest) widest = sum
                sum = 0f
                line = wordLine[i]
            }
            sum += ink.measureText(glyphs[i])
        }
        if (sum > widest) widest = sum
        return widest / measure
    }

    /** Each printed line: its glyphs right to left, filled from edge to edge. */
    private fun layoutWords() {
        if (!ready || lineHeight <= 0f || boxes.size != glyphs.size) return
        var line = 1
        while (line <= lines) {
            val indices = ArrayList<Int>()
            for (i in glyphs.indices) if (wordLine[i] == line) indices.add(i)
            if (indices.isEmpty()) {
                line++
                continue
            }
            var sum = 0f
            val widths = FloatArray(indices.size)
            for (k in indices.indices) {
                widths[k] = ink.measureText(glyphs[indices[k]])
                sum += widths[k]
            }
            val count = indices.size
            // SPEC (the user's decision, 20 Dec): a full line is filled edge to edge, but a short
            // line keeps the print's own spacing. Stretching every line to the margin opened
            // holes between the words of the basmala and the Fatiha's short verses.
            val natural = (ink.measureText(" ") * 2.2f).coerceAtLeast(1f)
            val spread = if (count <= 1) 0f else ((textRight - textLeft) - sum) / (count - 1)
            // A line that fills the measure is set edge to edge; a short line keeps the print's
            // own spacing and stands in the middle of the measure, which is what the basmala and
            // the Fatiha's short verses do on the page.
            val gap = if (count <= 1) 0f else minOf(spread, natural)
            val total = sum + gap * (count - 1)
            val slack = ((textRight - textLeft) - total).coerceAtLeast(0f)
            val lineTop = textTop + (line - 1) * lineHeight
            var x = textRight - slack / 2f
            for (k in indices.indices) {
                x -= widths[k]
                boxes[indices[k]].set(x, lineTop, x + widths[k], lineTop + lineHeight)
                x -= gap
            }
            line++
        }
    }

    override fun onDraw(canvas: Canvas) {
        if (!ready) return
        if (boxes.isEmpty() || boxes[0].width() == 0f) layoutWords()
        canvas.drawRect(sheet, frame)
        // SPEC: the print's own frame, the same three pieces as the written page.
        MushafFrame.draw(canvas, context, sheet, palette.night, palette.bg, resources.displayMetrics.density)
        if (selecting) {
            val from = minOf(anchorWord, lastWord).coerceAtLeast(0)
            val to = maxOf(anchorWord, lastWord).coerceAtMost(boxes.size - 1)
            for (i in from..to) {
                boxes.getOrNull(i)?.let { canvas.drawRoundRect(it, 3f, 3f, wash) }
            }
        }
        if (tajweed && lineLayouts.isNotEmpty()) {
            drawTajweedLines(canvas)
        } else {
            for (i in glyphs.indices) {
                val box = boxes[i]
                if (box.width() == 0f) continue
                canvas.drawText(glyphs[i], box.left, box.bottom - lineHeight * 0.22f, ink)
            }
        }
        drawSurahBand(canvas)
        drawHeader(canvas)
        drawFoot(canvas)
    }

    /**
     * SPEC (the reference the user sent): the surah's name and the juz stand inside the frame's
     * own top band, on every page - the juz at the right, the surah at the left - not on the
     * paper and not in the margin.
     */
    private fun drawHeader(canvas: Canvas) {
        val density = resources.displayMetrics.density
        val night = palette.night || com.gprayer.app.core.Prefs.nightTheme
        val inkBrown = if (night) MushafFrame.NIGHT_TINT else 0xFF4A3520.toInt()
        val band = MushafFrame.bandOf(sheet.width())
        // 3.0% of the page's width - the reference's own size, and the smallest that stays readable.
        header.textSize = 0.030f * sheet.width()
        header.typeface = com.gprayer.app.core.Fonts.regular(context)
        val fm = header.fontMetrics
        // SPEC (the reference, measured off the band itself): 19% ornament, then the cream panel
        // for 47% of the band, then 34% ornament down to the inner rule - so the ornament runs both
        // above and below the name and nothing of the panel reaches the page's outer edge.
        val sliceTop = sheet.top + band * 0.19f
        val sliceBottom = sheet.top + band * 0.66f
        val baseline = (sliceTop + sliceBottom) / 2f - (fm.ascent + fm.descent) / 2f
        val pad = 8f * density
        val panel = androidx.core.content.ContextCompat.getDrawable(
            context,
            if (night) com.gprayer.app.R.drawable.ic_ksu_names_night else com.gprayer.app.R.drawable.ic_ksu_names
        )
        for (label in listOf(juzLabel to true, surahLabel to false)) {
            val text = label.first
            val width = header.measureText(text) + pad * 2f
            val left = if (label.second) textRight - width else textLeft
            bandSlip.set(left, sliceTop, left + width, sliceBottom)
            if (panel != null) {
                panel.setBounds(
                    Math.round(bandSlip.left), Math.round(bandSlip.top),
                    Math.round(bandSlip.right), Math.round(bandSlip.bottom)
                )
                panel.draw(canvas)
            }
            // The name is clipped to its panel: a letter never leaves the cream.
            val save = canvas.save()
            canvas.clipRect(bandSlip)
            header.color = inkBrown
            header.textAlign = Paint.Align.CENTER
            canvas.drawText(
                text,
                bandSlip.centerX(),
                baseline,
                header
            )
            canvas.restoreToCount(save)
        }
    }

    /**
     * SPEC (the design): a page where a surah begins carries the print's own band in the rows it
     * leaves blank for it - the text block never moves a line, and the band is cut down if those
     * rows are shorter than the band.
     */
    private fun drawSurahBand(canvas: Canvas) {
        if (surahStartLine < 0) return
        val space = (firstUsedLine - 1) * lineHeight
        if (space <= 0f) return
        val night = palette.night || com.gprayer.app.core.Prefs.nightTheme
        val bandH = minOf(0.087f * sheet.height(), space * 0.92f)
        val top = paperRect.top + (space - bandH) / 2f
        stripRect.set(paperRect.left, top, paperRect.right, top + bandH)
        val art = androidx.core.content.ContextCompat.getDrawable(
            context,
            if (night) com.gprayer.app.R.drawable.ic_ksu_surah_band_night else com.gprayer.app.R.drawable.ic_ksu_surah_band
        )
        if (art != null) {
            art.setBounds(
                Math.round(stripRect.left), Math.round(stripRect.top),
                Math.round(stripRect.right), Math.round(stripRect.bottom)
            )
            art.draw(canvas)
        }
        header.typeface = com.gprayer.app.core.Fonts.regular(context)
        header.textSize = 0.033f * sheet.width()
        header.color = if (night) MushafFrame.NIGHT_TINT else 0xFF4A3520.toInt()
        header.textAlign = Paint.Align.CENTER
        val fm = header.fontMetrics
        canvas.drawText(
            surahLabel,
            stripRect.centerX(),
            stripRect.centerY() - (fm.ascent + fm.descent) / 2f,
            header
        )
    }

    /** SPEC: the page's number in its 38 x 17dp medallion on the frame's foot edge. */
    private fun drawFoot(canvas: Canvas) {
        val density = resources.displayMetrics.density
        val red = if (palette.night) MushafFrame.NIGHT_TINT else 0xFFB03A2A.toInt()
        val band = MushafFrame.bandOf(sheet.width())
        val cx = sheet.centerX()
        // The same share of the foot band as the name panel takes of the head band: 19% ornament,
        // then the medallion for 47% of the band, then 34% ornament to the inner rule.
        val half = 0.062f * sheet.width()
        val h = band * 0.235f
        val my = sheet.bottom - band * 0.425f
        footRect.set(cx - half, my - h, cx + half, my + h)
        header.color = palette.bg
        header.style = Paint.Style.FILL
        canvas.drawRoundRect(footRect, h, h, header)
        header.color = red
        header.style = Paint.Style.STROKE
        header.strokeWidth = 0.7f * density
        canvas.drawRoundRect(footRect, h, h, header)
        header.style = Paint.Style.FILL
        header.textAlign = Paint.Align.CENTER
        header.textSize = 11f * density
        val fm = header.fontMetrics
        canvas.drawText(pageLabel, cx, footRect.centerY() - (fm.ascent + fm.descent) / 2f, header)
    }

    /** Each printed line stretched inside its own strip, about the right edge it starts from. */
    private fun drawTajweedLines(canvas: Canvas) {
        val width = textRight - textLeft
        if (width <= 0f) return
        val last = lineLayouts.size - 1
        for (k in lineLayouts.indices) {
            val layout = lineLayouts[k] ?: continue
            if (layout.lineCount <= 0) continue
            // The line stands on its own printed line number, so a page whose first lines are the
            // surah's band keeps its fifteen lines in the same places as the print.
            val lineNo = if (k < lineNumbers.size) lineNumbers[k] else k + 1
            val top = textTop + (lineNo - 1) * lineHeight
            // SPEC: every line reaches the inner width, like the printed page: the line's own
            // ink is what is stretched, measured from its left edge to its right one.
            val natural = layout.getLineRight(0) - layout.getLineLeft(0)
            val stretch = if (natural <= 0f) 1f else width / natural
            canvas.save()
            canvas.clipRect(textLeft, top, textRight, top + lineHeight)
            canvas.translate(textLeft, top)
            canvas.scale(stretch, 1f, width, 0f)
            layout.draw(canvas)
            canvas.restore()
        }
    }

    /** The word under a point, or -1 when the point is between the lines. */
    fun wordAt(x: Float, y: Float): Int {
        for (i in boxes.indices) {
            val box = boxes[i]
            if (x >= box.left && x <= box.right && y >= box.top && y <= box.bottom) return i
        }
        return -1
    }

    /** The word of a verse to start marking from, or the first word of the page. */
    fun beginSelection(surah: Int, ayah: Int) {
        val index = (0 until texts.size).firstOrNull {
            !markers[it] && wordSurah[it] == surah && wordAyah[it] == ayah
        } ?: (0 until texts.size).firstOrNull { !markers[it] && texts[it].isNotEmpty() }
        if (index == null) return
        selecting = true
        anchorWord = index
        lastWord = index
        onSelectionChanged?.invoke()
        invalidate()
    }

    fun extendSelection(x: Float, y: Float) {
        if (!selecting) return
        val index = wordAt(x, y)
        if (index >= 0 && index != lastWord) {
            lastWord = index
            onSelectionChanged?.invoke()
            invalidate()
        }
    }

    fun endSelection() {
        if (!selecting) return
        selecting = false
        anchorWord = -1
        lastWord = -1
        onSelectionChanged?.invoke()
        invalidate()
    }

    fun isSelecting(): Boolean = selecting

    /** The selected words, in reading order, with the ayah marks left out of the text. */
    fun selectedText(): String {
        if (!selecting || anchorWord < 0 || lastWord < 0) return ""
        val from = minOf(anchorWord, lastWord).coerceAtLeast(0)
        val to = maxOf(anchorWord, lastWord).coerceAtMost(texts.size - 1)
        if (to < from) return ""
        val out = StringBuilder()
        for (i in from..to) {
            if (markers[i] || texts[i].isEmpty()) continue
            if (out.isNotEmpty()) out.append(' ')
            out.append(texts[i])
        }
        return out.toString()
    }

    fun copySelection(): Boolean {
        val text = selectedText()
        if (text.isBlank()) return false
        val manager = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
            ?: return false
        manager.setPrimaryClip(ClipData.newPlainText("quran", text))
        endSelection()
        return true
    }

    override fun onInitializeAccessibilityNodeInfo(info: android.view.accessibility.AccessibilityNodeInfo) {
        super.onInitializeAccessibilityNodeInfo(info)
        // SPEC: the words the page carries are what a screen reader reads, not the glyphs.
        if (ready) info.text = pageText()
    }

    override fun onTouchEvent(event: MotionEvent): Boolean {
        if (!ready) return false
        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                if (selecting) {
                    extendSelection(event.x, event.y)
                    return true
                }
                downAt = System.currentTimeMillis()
                return true
            }
            MotionEvent.ACTION_MOVE -> {
                if (selecting) extendSelection(event.x, event.y)
                return true
            }
            MotionEvent.ACTION_UP -> {
                if (selecting) return true
                val index = wordAt(event.x, event.y)
                if (index >= 0) {
                    val held = System.currentTimeMillis() - downAt > 380L
                    if (held) {
                        onAyahLongPress?.invoke(wordSurah[index], wordAyah[index])
                    } else {
                        onAyahClick?.invoke(wordSurah[index], wordAyah[index])
                    }
                    return true
                }
                onPageTap?.invoke()
                return true
            }
        }
        return super.onTouchEvent(event)
    }
}
