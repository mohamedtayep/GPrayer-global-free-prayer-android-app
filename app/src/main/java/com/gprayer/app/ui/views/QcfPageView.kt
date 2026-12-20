package com.gprayer.app.ui.views

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.RectF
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
    private var header = Paint(Paint.ANTI_ALIAS_FLAG)
    private var surahLabel = ""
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
        surahLabel = context.getString(
            com.gprayer.app.R.string.surah_band,
            com.gprayer.app.core.QuranMeta.name(com.gprayer.app.core.QuranPages.surahOfPage(context, page))
        )
        juzLabel = context.getString(
            com.gprayer.app.R.string.juz_label,
            com.gprayer.app.core.Digits.of(com.gprayer.app.core.QuranPages.juzOfPage(context, page))
        )
        pageLabel = com.gprayer.app.core.Digits.of(page)
        ink.typeface = face
        ink.color = palette.text
        wash.color = (palette.gold and 0x00FFFFFF) or 0x33000000
        frame.color = palette.stroke
        frame.strokeWidth = resources.displayMetrics.density
        ready = true
        if (width > 0 && height > 0) place()
        invalidate()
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
        // SPEC (spec-page-styles): the printed band is 55dp, the text stands 4dp inside it, and
        // the page's own header strip takes the next 30dp.
        val band = MushafFrame.BAND_DP * density
        val side = band + 4f * density
        textLeft = sheet.left + side
        textRight = sheet.right - side
        textTop = sheet.top + band + 4f * density + 30f * density
        val bottom = sheet.bottom - band - 11f * density
        // The page's own last line, so a page that ends a surah does not carry blank pitch.
        val used = if (wordLine.isEmpty()) lines else wordLine.max().coerceIn(1, lines)
        lineHeight = (bottom - textTop) / used.coerceAtLeast(1)
        ink.textSize = lineHeight / 2.86f
        boxes.clear()
        for (i in glyphs.indices) boxes.add(RectF())
        layoutWords()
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
            val gap = if (count <= 1) 0f else ((textRight - textLeft) - sum) / (count - 1)
            val lineTop = textTop + (line - 1) * lineHeight
            var x = textRight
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
        for (i in glyphs.indices) {
            val box = boxes[i]
            if (box.width() == 0f) continue
            canvas.drawText(glyphs[i], box.left, box.bottom - lineHeight * 0.22f, ink)
        }
        drawHeader(canvas)
        drawFoot(canvas)
    }

    /** SPEC: the surah's name at the head's right and the juz's at its left, both in the red. */
    private fun drawHeader(canvas: Canvas) {
        val density = resources.displayMetrics.density
        val red = if (palette.night || com.gprayer.app.core.Prefs.nightTheme) {
            MushafFrame.NIGHT_TINT
        } else {
            0xFFB03A2A.toInt()
        }
        header.color = red
        header.typeface = com.gprayer.app.core.Fonts.bold(context)
        header.textSize = 13f * density
        val baseline = sheet.top + MushafFrame.BAND_DP * density + 4f * density + 20f * density
        header.textAlign = Paint.Align.RIGHT
        canvas.drawText(surahLabel, textRight, baseline, header)
        header.textSize = 12f * density
        header.textAlign = Paint.Align.LEFT
        canvas.drawText(juzLabel, textLeft, baseline, header)
    }

    /** SPEC: the page's number in its 38 x 17dp medallion on the frame's foot edge. */
    private fun drawFoot(canvas: Canvas) {
        val density = resources.displayMetrics.density
        val red = if (palette.night) MushafFrame.NIGHT_TINT else 0xFFB03A2A.toInt()
        val cx = sheet.centerX()
        val cy = sheet.bottom - 8.5f * density
        val half = 19f * density
        val h = 8.5f * density
        footRect.set(cx - half, cy - h, cx + half, cy + h)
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
        canvas.drawText(pageLabel, cx, cy - (fm.ascent + fm.descent) / 2f, header)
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
