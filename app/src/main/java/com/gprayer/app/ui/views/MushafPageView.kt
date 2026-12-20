package com.gprayer.app.ui.views

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.RectF
import android.text.TextPaint
import android.util.AttributeSet
import android.view.GestureDetector
import android.view.MotionEvent
import android.view.View
import com.gprayer.app.core.Fonts
import com.gprayer.app.core.MushafLayout
import com.gprayer.app.core.MushafPages
import com.gprayer.app.core.Palette
import com.gprayer.app.core.Prefs
import com.gprayer.app.core.QuranDisplay

/**
 * SPEC: the user's decision (20 Dec) - the reader shows the printed mushaf's own page as an
 * image, and this is the invisible layer over it: it knows where every word of the page stands,
 * so a finger on a verse opens that verse, and the verse being read can be marked without
 * touching a single pixel of the page itself.
 *
 * The positions are not drawn from the image: they are the printed page's own geometry - the
 * text block is the block the page sets (a tenth of its width at each side, a tenth of its height
 * at the head and six hundredths at the foot), it is cut into as many rows as the page has lines,
 * and each row's words take the room their own letters take. That is how the printed page
 * justifies, so a tap lands on the word the print put there.
 */
class MushafPageView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null
) : View(context, attrs) {

    var onAyahClick: ((surah: Int, ayah: Int) -> Unit)? = null
    var onAyahLongPress: ((surah: Int, ayah: Int, x: Float, y: Float) -> Unit)? = null
    var onPageTap: (() -> Unit)? = null
    var onPageDoubleTap: (() -> Unit)? = null

    /** A word the tajweed pack coloured: the rule it carries, and where the finger was. */
    var onTajweedWord: ((surah: Int, ayah: Int, ruleId: String, x: Float, y: Float) -> Unit)? = null

    /** The tajweed switch: colour the words the pack marks, or leave the page plain. */
    private var tajweed = false

    /** The room the reader's own bars take at the foot, so the page never sits under them. */
    var bottomInsetPx: Int = 0
        set(value) {
            field = value
            requestLayout()
            invalidate()
        }

    private var page = 0
    private var bitmap: Bitmap? = null
    private var night = false
    private var ink = 0xFF2B2118.toInt()
    private var paper = 0xFFF7F1E4.toInt()
    private var gold = 0xFF8A6321.toInt()
    private var background = 0xFFEDE6D6.toInt()

    private val pageRect = RectF()
    private val fill = Paint(Paint.ANTI_ALIAS_FLAG)
    private val pagePaint = Paint(Paint.FILTER_BITMAP_FLAG or Paint.DITHER_FLAG)
    private val measure = TextPaint(Paint.ANTI_ALIAS_FLAG)
    private val number = Paint(Paint.ANTI_ALIAS_FLAG)
    private val markPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val washPaint = Paint(Paint.ANTI_ALIAS_FLAG)

    // Every word of the page as one box, and the verse it belongs to.
    private var boxSurah = IntArray(0)
    private var boxAyah = IntArray(0)
    private var boxLeft = FloatArray(0)
    private var boxRight = FloatArray(0)
    private var boxTop = FloatArray(0)
    private var boxBottom = FloatArray(0)
    private var boxRule: Array<String?> = arrayOfNulls(0)
    private var boxColor = IntArray(0)
    private var boxes = 0

    private var markedSurah = -1
    private var markedAyah = -1

    private val detector = GestureDetector(context, object : GestureDetector.SimpleOnGestureListener() {
        override fun onSingleTapUp(e: MotionEvent): Boolean {
            val rule = ruleBoxAt(e.x, e.y)
            if (rule != null) {
                onTajweedWord?.invoke(rule.first, rule.second, rule.third, e.x, e.y)
                return true
            }
            val hit = verseAt(e.x, e.y)
            if (hit != null) onAyahClick?.invoke(hit.first, hit.second) else onPageTap?.invoke()
            return true
        }

        override fun onLongPress(e: MotionEvent) {
            val hit = verseAt(e.x, e.y) ?: return
            onAyahLongPress?.invoke(hit.first, hit.second, e.x, e.y)
        }

        override fun onDoubleTap(e: MotionEvent): Boolean {
            onPageDoubleTap?.invoke()
            return true
        }
    })

    /** The page this view shows, and the palette it is drawn in. */
    fun setPage(context: Context, page: Int, palette: Palette) {
        this.page = page
        background = palette.bg
        night = palette.night
        paper = if (palette.night) 0xFF12191B.toInt() else 0xFFF7F1E4.toInt()
        ink = if (palette.night) 0xFFF1E6CE.toInt() else 0xFF2B2118.toInt()
        gold = palette.gold
        markedSurah = -1
        markedAyah = -1
        tajweed = Prefs.tajweed
        bitmap = MushafPages.bitmap(context, page)
        number.typeface = Fonts.bold(context)
        number.textAlign = Paint.Align.CENTER
        measure.typeface = Fonts.mushaf(context)
        computePageRect()
        buildLayer(context, page)
        invalidate()
    }

    /** Marks the verse being read, or lifts the mark when both are -1. */
    fun setHighlight(surah: Int, ayah: Int) {
        if (markedSurah == surah && markedAyah == ayah) return
        markedSurah = surah
        markedAyah = ayah
        invalidate()
    }

    fun clearHighlight() = setHighlight(-1, -1)

    /** The tajweed switch changed: the page's words are marked again, or left plain. */
    fun setTajweed(on: Boolean) {
        if (tajweed == on) return
        tajweed = on
        buildLayer(context, page)
        invalidate()
    }

    override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) {
        super.onSizeChanged(w, h, oldw, oldh)
        computePageRect()
        if (page > 0) buildLayer(context, page)
    }

    /**
     * The image, fitted and centred in what the reader's bars leave. Its own proportions are the
     * printed page's, so nothing is stretched.
     */
    private fun computePageRect() {
        val availableW = width.toFloat()
        val availableH = (height - bottomInsetPx).coerceAtLeast(1).toFloat()
        val bmp = bitmap
        if (bmp == null || bmp.width <= 0 || bmp.height <= 0) {
            pageRect.set(0f, 0f, availableW, availableH)
            return
        }
        val scale = kotlin.math.min(availableW / bmp.width, availableH / bmp.height)
        val w = bmp.width * scale
        val h = bmp.height * scale
        val left = (availableW - w) / 2f
        val top = (availableH - h) / 2f
        pageRect.set(left, top, left + w, top + h)
    }

    /**
     * Where every word of this page stands, in the page's own coordinates. The layout file gives
     * the page's lines and the words of each line; the block's own proportions and the width of
     * each word's letters give the rest, and the words are laid right to left, the way the page
     * sets them.
     */
    private fun buildLayer(context: Context, page: Int) {
        boxes = 0
        if (page <= 0 || pageRect.width() <= 0f) return
        val printed = try {
            MushafLayout.await(context)
        } catch (e: Exception) {
            null
        } ?: return
        if (!printed.has(page)) return
        val lines = printed.lineCount(page)
        if (lines <= 0) return
        val blockLeft = pageRect.left + pageRect.width() * SIDE
        val blockRight = pageRect.right - pageRect.width() * SIDE
        val blockTop = pageRect.top + pageRect.height() * HEAD
        val blockBottom = pageRect.bottom - pageRect.height() * FOOT
        val blockWidth = blockRight - blockLeft
        val blockHeight = blockBottom - blockTop
        if (blockWidth <= 0f || blockHeight <= 0f) return
        val pitch = blockHeight / lines
        // The printed page's own ratio: the em is the pitch over 2.86, so a word's measured width
        // is the width the print gives it.
        measure.textSize = (pitch / PITCH_OF_EM).coerceAtLeast(1f)

        val capacity = printed.lineCount(page) * 12
        boxSurah = IntArray(capacity)
        boxAyah = IntArray(capacity)
        boxLeft = FloatArray(capacity)
        boxRight = FloatArray(capacity)
        boxTop = FloatArray(capacity)
        boxBottom = FloatArray(capacity)
        boxRule = arrayOfNulls(capacity)
        boxColor = IntArray(capacity)

        val verses = HashMap<Int, List<String>>(4)
        val spaces = HashMap<Long, VerseText>(32)
        val pack = if (tajweed) com.gprayer.app.core.TajweedPack.forContext(context) else null
        val rules = HashMap<Long, List<com.gprayer.app.core.TajweedPack.Span>>(32)
        for (line in 0 until lines) {
            if (printed.kind(page, line) != MushafLayout.KIND_TEXT) continue
            val count = printed.wordCount(page, line)
            if (count <= 0) continue
            val words = ArrayList<String>(count)
            val owners = ArrayList<IntArray>(count)
            val wordStarts = ArrayList<Int>(count)
            val wordEnds = ArrayList<Int>(count)
            val wordVerses = ArrayList<VerseText?>(count)
            for (k in 0 until count) {
                val word = printed.word(page, line, k)
                val s = MushafLayout.surahOf(word)
                val a = MushafLayout.ayahOf(word)
                val index = MushafLayout.indexOf(word)
                val parts = verseWords(context, verses, spaces, s, a) ?: continue
                if (index < 1 || index > parts.words.size) continue
                words.add(parts.words[index - 1])
                owners.add(intArrayOf(s, a))
                wordStarts.add(parts.starts[index - 1])
                wordEnds.add(parts.ends[index - 1])
                wordVerses.add(parts)
            }
            if (words.isEmpty()) continue
            val widths = FloatArray(words.size)
            var total = 0f
            for (i in words.indices) {
                widths[i] = measure.measureText(words[i]).coerceAtLeast(1f)
                total += widths[i]
            }
            if (total <= 0f) continue
            // Justified: every word takes its share of the line, and the line fills the block.
            var x = blockRight
            val top = blockTop + line * pitch
            val bottom = top + pitch
            for (i in words.indices) {
                val w = widths[i] / total * blockWidth
                if (boxes >= boxSurah.size) break
                boxSurah[boxes] = owners[i][0]
                boxAyah[boxes] = owners[i][1]
                boxRight[boxes] = x
                boxLeft[boxes] = x - w
                boxTop[boxes] = top
                boxBottom[boxes] = bottom
                // SPEC: a word the pack marks carries its rule's colour, drawn over the page as a
                // wash so the printed letters stay the page's own.
                if (pack != null) {
                    val verse = wordVerses[i]
                    val rule = verse?.let {
                        ruleAt(pack, rules, owners[i][0], owners[i][1], it, wordStarts[i], wordEnds[i])
                    }
                    if (rule != null) {
                        val category = com.gprayer.app.core.TajweedColors.categoryOf(context, rule)
                        val color = com.gprayer.app.core.TajweedColors.colorFor(category, night)
                        if (color != null && category != com.gprayer.app.core.TajweedColors.NONE) {
                            boxRule[boxes] = rule
                            boxColor[boxes] = color
                        }
                    }
                }
                boxes++
                x -= w
            }
        }
    }

    /**
     * A verse's words and where each one starts and ends in the verse: the tajweed pack's
     * positions are code points of this very text, so a word's own range is what a rule is
     * matched against.
     */
    private class VerseText(
        val text: String,
        val words: List<String>,
        val starts: IntArray,
        val ends: IntArray
    )

    /** A verse's words, split once per page build. */
    private fun verseWords(
        context: Context,
        verses: HashMap<Int, List<String>>,
        spaces: HashMap<Long, VerseText>,
        surah: Int,
        ayah: Int
    ): VerseText? {
        val key = (surah.toLong() shl 32) or (ayah.toLong() and 0xffffffffL)
        spaces[key]?.let { return it }
        val all = verses[surah] ?: try {
            QuranDisplay.surah(context, surah)
        } catch (e: Exception) {
            return null
        }.also { verses[surah] = it }
        if (ayah < 1 || ayah > all.size) return null
        val text = QuranDisplay.stripBasmala(context, surah, ayah, all[ayah - 1])
        val out = ArrayList<String>(16)
        val starts = ArrayList<Int>(16)
        val ends = ArrayList<Int>(16)
        var i = 0
        while (i < text.length) {
            while (i < text.length && text[i].isWhitespace()) i++
            val start = i
            while (i < text.length && !text[i].isWhitespace()) i++
            if (i > start) {
                out.add(text.substring(start, i))
                starts.add(start)
                ends.add(i)
            }
        }
        val verse = VerseText(text, out, starts.toIntArray(), ends.toIntArray())
        spaces[key] = verse
        return verse
    }

    /** The verse under a point, or the nearest word of the line the point is on. */
    /**
     * The rule a word carries, or null. The pack's positions are code points of the verse, so the
     * word's own char range is turned into code points first, and the first rule that touches it
     * is the word's rule.
     */
    private fun ruleAt(
        pack: com.gprayer.app.core.TajweedPack,
        cache: HashMap<Long, List<com.gprayer.app.core.TajweedPack.Span>>,
        surah: Int,
        ayah: Int,
        verse: VerseText,
        start: Int,
        end: Int
    ): String? {
        val key = (surah.toLong() shl 32) or (ayah.toLong() and 0xffffffffL)
        val spans = cache[key] ?: try {
            pack.spans(surah, ayah)
        } catch (e: Exception) {
            emptyList()
        }.also { cache[key] = it }
        if (spans.isEmpty()) return null
        val from = verse.text.codePointCount(0, start)
        val to = verse.text.codePointCount(0, end)
        for (span in spans) {
            if (span.end <= from || span.start >= to) continue
            if (span.ruleId.isBlank()) continue
            return span.ruleId
        }
        return null
    }

    private fun verseAt(x: Float, y: Float): Pair<Int, Int>? {
        if (boxes == 0 || !pageRect.contains(x, y)) return null
        var nearest = -1
        var nearestDistance = Float.MAX_VALUE
        for (i in 0 until boxes) {
            if (y < boxTop[i] || y >= boxBottom[i]) continue
            if (x >= boxLeft[i] && x <= boxRight[i]) return boxSurah[i] to boxAyah[i]
            val distance = if (x < boxLeft[i]) boxLeft[i] - x else x - boxRight[i]
            if (distance < nearestDistance) {
                nearestDistance = distance
                nearest = i
            }
        }
        if (nearest >= 0) return boxSurah[nearest] to boxAyah[nearest]
        return null
    }

    /** The coloured word under a point, as surah, ayah and rule. */
    private fun ruleBoxAt(x: Float, y: Float): Triple<Int, Int, String>? {
        if (boxes == 0 || !pageRect.contains(x, y)) return null
        for (i in 0 until boxes) {
            if (y < boxTop[i] || y >= boxBottom[i]) continue
            if (x < boxLeft[i] || x > boxRight[i]) continue
            val rule = boxRule.getOrNull(i) ?: continue
            return Triple(boxSurah[i], boxAyah[i], rule)
        }
        return null
    }

    override fun onDraw(canvas: Canvas) {
        canvas.drawColor(background)
        fill.color = paper
        canvas.drawRect(pageRect, fill)
        val bmp = bitmap
        if (bmp != null) {
            canvas.drawBitmap(bmp, null, pageRect, pagePaint)
        } else {
            // A page whose image is not on the phone says which page it is instead of drawing
            // someone else's page.
            number.color = ink
            number.textSize = resources.displayMetrics.density * 20f
            canvas.drawText(page.toString(), pageRect.centerX(), pageRect.centerY(), number)
        }
        drawTajweed(canvas)
        drawMark(canvas)
    }

    /** The tajweed wash, one word at a time, under the mark and over the page's own letters. */
    private fun drawTajweed(canvas: Canvas) {
        if (!tajweed || boxes == 0) return
        washPaint.style = Paint.Style.FILL
        for (i in 0 until boxes) {
            if (boxRule.getOrNull(i) == null) continue
            washPaint.color = (boxColor[i] and 0x00FFFFFF) or 0x40000000
            canvas.drawRoundRect(boxLeft[i], boxTop[i] + dp(1f), boxRight[i], boxBottom[i] - dp(1f), dp(3f), dp(3f), washPaint)
        }
    }

    /** The verse being read, marked over the image without touching it. */
    private fun drawMark(canvas: Canvas) {
        if (markedSurah < 0 || boxes == 0) return
        markPaint.color = (gold and 0x00FFFFFF) or 0x33000000
        markPaint.style = Paint.Style.FILL
        var lineTop = Float.NaN
        var left = 0f
        var right = 0f
        for (i in 0 until boxes) {
            if (boxSurah[i] != markedSurah || boxAyah[i] != markedAyah) continue
            if (lineTop.isNaN()) {
                lineTop = boxTop[i]
                left = boxLeft[i]
                right = boxRight[i]
            } else if (boxTop[i] == lineTop) {
                left = kotlin.math.min(left, boxLeft[i])
                right = kotlin.math.max(right, boxRight[i])
            } else {
                canvas.drawRoundRect(left, lineTop, right, boxBottom[i - 1], dp(4f), dp(4f), markPaint)
                lineTop = boxTop[i]
                left = boxLeft[i]
                right = boxRight[i]
            }
        }
        if (!lineTop.isNaN()) {
            canvas.drawRoundRect(left, lineTop, right, lineTop + (boxBottom[boxes - 1] - boxTop[boxes - 1]), dp(4f), dp(4f), markPaint)
        }
    }

    private fun dp(value: Float): Float = value * resources.displayMetrics.density

    override fun onTouchEvent(event: MotionEvent): Boolean {
        detector.onTouchEvent(event)
        return true
    }

    private companion object {
        /** The printed page's own text block, as fractions of the page. */
        const val SIDE = 0.1035f
        const val HEAD = 0.10f
        const val FOOT = 0.06f

        /** The printed page's pitch over its em: the ratio the page itself is set at. */
        const val PITCH_OF_EM = 2.86f
    }
}
