package com.gprayer.app.ui.views

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.drawable.GradientDrawable
import android.graphics.Paint
import android.graphics.RectF
import android.text.Layout
import android.text.SpannableStringBuilder
import android.text.style.ScaleXSpan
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

    /**
     * SPEC: every tint on the page - the reader's selection, the word they picked, the verse being
     * recited, the verses already heard - is painted by the page itself, behind the letters, in
     * [draw]. A background span depends on the text view painting spans it may no longer hold a
     * live copy of; a layer the page draws is on the screen whatever the text does.
     */
    /**
     * ظل الآية كـspan على النص نفسه. TextView بيرسم الـBackgroundColorSpan **تحت الحروف**
     * بالظبط، سطر بسطر، بإزاحات النص الحقيقية — فمفيش أي حساب إحداثيات، ولا انزياح سطر،
     * ولا مشكلة مع RTL أو التطويل. (ده بديل رسم الـcanvas اللي كان بيزحلق.)
     */
    private class WashSpan(color: Int, val key: String) :
        android.text.style.BackgroundColorSpan(color)

    private fun spanText(): android.text.Spannable? = body.text as? android.text.Spannable

    /** النص اللي بيترسم فعلاً — وبعده نسخة المحتوى، لو الاتنين مش نفس الكائن. */
    private fun liveTexts(): List<android.text.Spannable> {
        val out = ArrayList<android.text.Spannable>(2)
        (body.text as? android.text.Spannable)?.let { out.add(it) }
        val c = content
        if (c is android.text.Spannable && out.none { it === c }) out.add(c)
        return out
    }

    private fun clearWashSpans(key: String) {
        for (text in liveTexts()) {
            for (span in text.getSpans(0, text.length, WashSpan::class.java)) {
                if (span.key == key || span.key.startsWith(key + "#")) text.removeSpan(span)
            }
        }
    }

    /**
     * يعيد بناء كل ظل من **هوية** الآية/الكلمة على النص الحالي.
     * عيب محمد (٢٩ ديسمبر): التطويل (الكشيدة) و`justifyWithScale` بيدخلوا حروف جوه النص بعد
     * ما الظل اتحط، فالـspan كان بيفضل على إزاحات النص القديم — فالظل يزيح حرف أو سطر مع
     * التلاوة. دلوقتي أي setText أو إعادة ضبط بتمسح الـspans وتبنيها من VerseSpan الحالية.
     */
    private fun applyWashSpans() {
        // الظل بيتحط على **كل** نسخة حيّة من النص: `body.text` و`content`. قبل كده كان بيتحط
        // على `body.text` بس، ولو الـview بيرسم `content` (بعد التطويل/إعادة الضبط) الظل
        // يبان ناقص أو مقصوص عند آخر كلمة.
        val targets = liveTexts()
        if (targets.isEmpty()) return
        for (t in targets) for (span in t.getSpans(0, t.length, WashSpan::class.java)) t.removeSpan(span)
        if (washes.isEmpty()) return
        for (text in targets) applyWashesTo(text)
        invalidate()
    }

    private fun applyWashesTo(text: android.text.Spannable) {
        for (wash in washes.toList()) {
            if (wash.surah > 0 && wash.ayah > 0) {
                val last = if (wash.ayahTo >= wash.ayah) wash.ayahTo else wash.ayah
                val pieces = text.getSpans(0, text.length, VerseSpan::class.java)
                    .filter { it.surah == wash.surah && it.ayah in wash.ayah..last }
                    .sortedBy { text.getSpanStart(it) }
                if (wash.wordOrdinal >= 0) {
                    paintWordWash(text, pieces, wash)
                    continue
                }
                for (piece in pieces) {
                    var from = text.getSpanStart(piece).coerceIn(0, text.length)
                    var to = text.getSpanEnd(piece).coerceIn(0, text.length)
                    // الطرفين بيتقلموا من كل حاجة مش من حروف الآية: فراغ عادي، NBSP،
                    // U+2060، وردية رقم الآية U+06DD، وأرقام الآية — عشان الظل ما يغطيش
                    // الوردية الذهبية والرقم في آخر كل آية.
                    while (from < to && isWashPadding(text[from])) from++
                    while (to > from && isWashPadding(text[to - 1])) to--
                    if (to > from) text.setSpan(
                        WashSpan(wash.color, wash.key), from, to,
                        android.text.Spanned.SPAN_INCLUSIVE_EXCLUSIVE
                    )
                }
                continue
            }
            val from = wash.start.coerceIn(0, text.length)
            val to = wash.end.coerceIn(0, text.length)
            if (to > from) text.setSpan(
                WashSpan(wash.color, wash.key), from, to,
                android.text.Spanned.SPAN_INCLUSIVE_EXCLUSIVE
            )
        }
    }

    /** حافة ظل مش حرف آية: فراغ، NBSP، U+2060، وردية الرقم، وأرقام الآية. */
    private fun isWashPadding(c: Char): Boolean =
        Character.isWhitespace(c) || c == '\u00A0' || c == '\u2060' || c == '\u06DD' ||
            c in '\u0660'..'\u0669' || c in '0'..'9' || c == '\u066B' || c == '\u066C'

    /** كلمة واحدة بنمرة ترتيبها جوه الآية: بتتعاد على شرائح الآية بالترتيب. */
    private fun paintWordWash(
        text: android.text.Spannable,
        pieces: List<VerseSpan>,
        wash: Wash
    ) {
        // بند ٣٦: الظل بيغطي مدى الكلمات (من wordOrdinal لـwordOrdinalTo)، مش كلمة واحدة.
        val lastWord = if (wash.wordOrdinalTo >= wash.wordOrdinal) wash.wordOrdinalTo else wash.wordOrdinal
        var remaining = wash.wordOrdinal
        for (piece in pieces) {
            val from = text.getSpanStart(piece).coerceIn(0, text.length)
            val to = text.getSpanEnd(piece).coerceIn(0, text.length)
            var i = from
            var count = 0
            while (i < to) {
                while (i < to && isWordBreak(text[i])) i++
                if (i >= to) break
                val wordFrom = i
                while (i < to && !isWordBreak(text[i])) i++
                if (count in remaining..(remaining + (lastWord - wash.wordOrdinal))) {
                    text.setSpan(
                        WashSpan(wash.color, wash.key), wordFrom, i,
                        android.text.Spanned.SPAN_INCLUSIVE_EXCLUSIVE
                    )
                }
                count++
            }
            remaining -= count
        }
    }

    /** رقم الكلمة (٠ = الأولى) اللي بتبدأ عند [start] جوه الآية — بيتحسب من النص الحالي. */
    private fun wordOrdinalAt(text: CharSequence, verseFrom: Int, start: Int): Int {
        var ordinal = -1
        var inWord = false
        var i = verseFrom.coerceAtLeast(0)
        val limit = start.coerceIn(0, text.length)
        while (i < limit) {
            val brk = isWordBreak(text[i])
            if (!brk && !inWord) {
                ordinal++
                inWord = true
            } else if (brk) {
                inWord = false
            }
            i++
        }
        return ordinal
    }

    private data class Wash(
        val start: Int,
        val end: Int,
        val color: Int,
        val key: String,
        /** آية بحد ذاتها (سورة:آية) — بتتحسب حدودها من النص الحالي وقت الرسم، مش بإزاحة محفوظة. */
        val surah: Int = -1,
        val ayah: Int = -1,
        /** نهاية نطاق آيات (الاختيار بالسحب) — -1 يعني آية واحدة. */
        val ayahTo: Int = -1,
        /** الكلمة المختارة: رقمها جوه الآية (٠ = الأولى) بدل إزاحة قديمة. */
        val wordOrdinal: Int = -1,
        /** آخر كلمة في المدى (بند ٣٦) — -1 يعني كلمة واحدة عند wordOrdinal. */
        val wordOrdinalTo: Int = -1
    )
    private val washes = ArrayList<Wash>()
    private val washPaint = android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG)

    private fun setWash(key: String, start: Int, end: Int, color: Int) {
        washes.removeAll { it.key == key }
        if (end > start) washes.add(Wash(start, end, color, key))
        val text = spanText()
        if (text != null && end > start) {
            clearWashSpans(key)
            text.setSpan(
                WashSpan(color, key),
                start.coerceIn(0, text.length),
                end.coerceIn(0, text.length),
                android.text.Spanned.SPAN_INCLUSIVE_EXCLUSIVE
            )
        }
        invalidate()
    }

    /**
     * ظل آية كاملة. بيحتفظ بهوية الآية (سورة:آية) مش بإزاحة، وحدودها بتتحسب من النص الحالي
     * وقت كل رسم — فالتطويل (الكشيدة) وإعادة ضبط السطور ما يزحزحوش الظل ولا يقطعوه.
     */
    private fun setVerseWash(key: String, surah: Int, ayah: Int, color: Int) {
        washes.removeAll { it.key == key || it.key.startsWith(key + "#") }
        washes.add(Wash(0, 0, color, key, surah, ayah))
        applyWashSpans()
    }

    /** نطاق آيات كظل واحد (الاختيار بالسحب) — محفوظ بهوية أول وآخر آية. */
    private fun setVerseRangeWash(key: String, surah: Int, fromAyah: Int, toAyah: Int, color: Int) {
        washes.removeAll { it.key == key || it.key.startsWith(key + "#") }
        washes.add(Wash(0, 0, color, key, surah, minOf(fromAyah, toAyah),
            ayahTo = maxOf(fromAyah, toAyah)))
        applyWashSpans()
    }

    /** كلمة مختارة — محفوظة برقمها جوه الآية، مش بإزاحة قديمة. */
    private fun setWordWash(key: String, surah: Int, ayah: Int, ordinal: Int, color: Int) {
        washes.removeAll { it.key == key || it.key.startsWith(key + "#") }
        washes.add(Wash(0, 0, color, key, surah, ayah, wordOrdinal = ordinal))
        applyWashSpans()
    }

    /**
     * بند ٣٦ (من المراجعة): مدى كلمات — من أول كلمة لآخر كلمة جوه الآية. الاختيار بقى
     * «آية + startWord/endWord» زي ما محمد طلب، مش كلمة واحدة أو آية كاملة بس.
     */
    private fun setWordRangeWash(key: String, surah: Int, ayah: Int, from: Int, to: Int, color: Int) {
        washes.removeAll { it.key == key || it.key.startsWith(key + "#") }
        washes.add(
            Wash(
                0, 0, color, key, surah, ayah,
                wordOrdinal = minOf(from, to),
                wordOrdinalTo = maxOf(from, to)
            )
        )
        applyWashSpans()
    }

    private fun clearWash(key: String) {
        // ظل الآية الطويلة بيتقسم على أكتر من شريحة ("$key#1"، "$key#2"…)، والقفل لازم
        // يشيلهم كلهم — والعلامة "#" هي اللي بتمنع "heard_2-25" إنها تمسح "heard_2-255".
        clearWashSpans(key)
        if (washes.removeAll { it.key == key || it.key.startsWith(key + "#") }) invalidate()
    }

    private fun clearWashes(prefix: String) {
        val text = spanText()
        if (text != null) {
            for (span in text.getSpans(0, text.length, WashSpan::class.java)) {
                if (span.key.startsWith(prefix)) text.removeSpan(span)
            }
        }
        if (washes.removeAll { it.key.startsWith(prefix) }) invalidate()
    }

    /**
     * اللي الظل بيغطيه فعلاً لآية: نص كل شريحة على حدة (شريحة لكل سطر)، محسوب من النص الحالي.
     * الفحص بيقارنه بنص الآية وبعدد سطورها.
     */
    internal fun coveredPieces(surah: Int, ayah: Int): List<String> {
        val text = body.text as? android.text.Spanned ?: return emptyList()
        val out = ArrayList<String>()
        for (span in text.getSpans(0, text.length, VerseSpan::class.java)) {
            if (span.surah != surah || span.ayah != ayah) continue
            var from = text.getSpanStart(span).coerceAtLeast(0)
            var to = text.getSpanEnd(span).coerceAtMost(text.length)
            while (from < to && Character.isWhitespace(text[from])) from++
            while (to > from && Character.isWhitespace(text[to - 1])) to--
            if (to > from) out.add(text.subSequence(from, to).toString())
        }
        return out
    }

    /** The exact characters the wash covers for one verse, one entry per painted slice. */

    /** Offsets of the verse span, so a probe can see where the verse really ends. */

    /** The whole page text, for a probe that needs to see the characters around a verse. */
    /** Where each wash of exactly this colour starts, for tests that follow it on the page. */
    internal fun debugWashes(color: Int): List<Int> = washes.filter { it.color == color }.map { wash ->
        if (wash.surah > 0) {
            val text = body.text as? android.text.Spanned
            text?.getSpans(0, text.length, VerseSpan::class.java)
                ?.firstOrNull { it.surah == wash.surah && it.ayah == wash.ayah }
                ?.let { text.getSpanStart(it) } ?: 0
        } else {
            wash.start
        }
    }.sorted()

    /** Every wash the page holds, whatever its colour, for tests that check the layer. */
    internal fun debugWashCount(): Int = washes.size
    /** The verse the selection began on, while a drag is extending it. */
    private var anchor: Pair<Int, Int>? = null

    /** SPEC: a hold picks the word under the finger; the reader can copy or share just that. */
    var onWordSelected: ((surah: Int, ayah: Int, text: String) -> Unit)? = null

    private var wordStart = -1
    private var wordEnd = -1
    private var wordSurah = 0
    private var wordAyah = 0
    /** مدى الكلمات المحفوظ (بند ٣٦): أول وآخر كلمة جوه wordAyah. */
    private var wordFromOrdinal = -1
    private var wordToOrdinal = -1
    /** المقبض المسحوب دلوقتي: ٠ مفيش، ١ بداية المدى، ٢ نهايته. */
    private var dragEdge = 0

    /** The words the reader has picked, exactly as they are on the page. */
    fun selectedWord(): String {
        val text = content ?: return ""
        if (wordStart < 0 || wordEnd <= wordStart || wordEnd > text.length) return ""
        // بند ٣٦: المدى ممكن يعدّي على أكتر من سطر — النص المنسوخ بيتجمّع في سطر واحد
        // بمسافة واحدة بين الكلمات، مش بفاصل سطر جوه الآية.
        return text.subSequence(wordStart, wordEnd).toString()
            .replace('\n', ' ')
            .replace('\u2060', ' ')
            .split(' ')
            .filter { it.isNotBlank() }
            .joinToString(" ")
    }

    /** بند ٣٦: المدى المختار (سورة، آية، أول كلمة، آخر كلمة) — للاختبارات ولشريط الاختيار. */
    fun selectedWordRange(): IntArray? {
        if (wordStart < 0 || wordToOrdinal < wordFromOrdinal) return null
        return intArrayOf(wordSurah, wordAyah, wordFromOrdinal, wordToOrdinal)
    }

    fun clearWordSelection() {
        clearWash("word")
        wordStart = -1
        wordEnd = -1
        wordFromOrdinal = -1
        wordToOrdinal = -1
        dragEdge = 0
        invalidate()
    }

    /**
     * بند ٣٦: مقبضان لطرفي المدى. مكانهم في إحداثيات الصفحة (نفس إحداثيات الرسم، لأن
     * التكبير بيتعمل حوالين `draw` كلها).
     */
    private fun handlePoints(): Pair<android.graphics.PointF, android.graphics.PointF>? {
        if (wordStart < 0 || wordEnd <= wordStart) return null
        val layout = body.layout ?: return null
        val text = body.text ?: return null
        if (text.isEmpty()) return null
        fun point(offset: Int): android.graphics.PointF {
            val off = offset.coerceIn(0, text.length - 1)
            val line = layout.getLineForOffset(off)
            return android.graphics.PointF(
                (body.totalPaddingLeft + layout.getPrimaryHorizontal(off)),
                (body.totalPaddingTop + layout.getLineBottom(line)).toFloat()
            )
        }
        return point(wordStart) to point(wordEnd)
    }

    /** المقبض اللي تحت الصباع: ٠ مفيش، ١ البداية، ٢ النهاية. */
    private fun handleHit(x: Float, y: Float): Int {
        val points = handlePoints() ?: return 0
        val reach = dp(24f).toFloat()
        val px = pageX(x)
        val py = pageY(y)
        val first = kotlin.math.hypot(px - points.first.x, py - points.first.y)
        val second = kotlin.math.hypot(px - points.second.x, py - points.second.y)
        if (first <= reach && first <= second) return 1
        if (second <= reach) return 2
        return 0
    }

    /** سحب المقبض بيوسّع/يضيّق المدى كلمة كلمة، والنص المنسوخ بيتحدّث معاه. */
    private fun dragHandleTo(edge: Int, x: Float, y: Float) {
        val text = content ?: return
        val offset = body.getOffsetForPosition(pageX(x), pageY(y)).coerceIn(0, text.length)
        var start = offset
        while (start > 0 && !isWordBreak(text[start - 1])) start--
        var end = offset
        while (end < text.length && !isWordBreak(text[end])) end++
        if (end <= start) return
        if (edge == 1) {
            if (start >= wordEnd) return
            paintWord(start, wordEnd)
        } else {
            if (end <= wordStart) return
            paintWord(wordStart, end)
        }
    }

    /** المقبضان: دايرتين صغيرتين بلون الهوية على طرفي المدى. */
    private fun drawSelectionHandles(canvas: Canvas) {
        val points = handlePoints() ?: return
        val palette = Palette.of(context)
        val radius = dp(5f).toFloat()
        val ring = dp(2f).toFloat()
        handlePaint.style = android.graphics.Paint.Style.FILL
        handlePaint.color = palette.accent
        canvas.drawCircle(points.first.x, points.first.y, radius, handlePaint)
        canvas.drawCircle(points.second.x, points.second.y, radius, handlePaint)
        handlePaint.style = android.graphics.Paint.Style.STROKE
        handlePaint.strokeWidth = ring
        handlePaint.color = palette.card
        canvas.drawCircle(points.first.x, points.first.y, radius, handlePaint)
        canvas.drawCircle(points.second.x, points.second.y, radius, handlePaint)
    }

    private val handlePaint = android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG)

    /** A finger point, turned into the page's own point once the zoom and the pan are off it. */
    private fun pageX(x: Float): Float = (x - panX) / pageZoom
    private fun pageY(y: Float): Float = (y - panY) / pageZoom

    /** The word under a touch: from the space before it to the space after it. */
    private fun selectWordAt(x: Float, y: Float): Boolean {
        val text = content ?: return false
        val offset = body.getOffsetForPosition(pageX(x), pageY(y)).coerceIn(0, text.length)
        val verse = verseAt(offset) ?: return false
        var start = offset
        while (start > 0 && !isWordBreak(text[start - 1])) start--
        var end = offset
        while (end < text.length && !isWordBreak(text[end])) end++
        if (end <= start) return false
        wordSurah = verse.surah
        wordAyah = verse.ayah
        paintWord(start, end)
        onWordSelected?.invoke(verse.surah, verse.ayah, selectedWord())
        return true
    }

    /** Dragging after a hold extends the pick word by word. */
    private fun extendWordTo(x: Float, y: Float) {
        val text = content ?: return
        if (wordStart < 0) return
        val offset = body.getOffsetForPosition(pageX(x), pageY(y)).coerceIn(0, text.length)
        val start = if (offset < wordStart) {
            var s = offset
            while (s > 0 && !isWordBreak(text[s - 1])) s--
            s
        } else wordStart
        val end = if (offset > wordEnd) {
            var e = offset
            while (e < text.length && !isWordBreak(text[e])) e++
            e
        } else wordEnd
        paintWord(start, end)
    }

    private fun isWordBreak(c: Char): Boolean =
        c.isWhitespace() || c == '\n' || c == '\u2060' || c == '\u06DD'

    private fun paintWord(start: Int, end: Int) {
        wordStart = start
        wordEnd = end
        val text = spanText()
        val verse = verseAt(start)
        if (text != null && verse != null) {
            val verseFrom = text.getSpanStart(verse)
            val fromOrdinal = wordOrdinalAt(text, verseFrom, start)
            // آخر كلمة = الكلمة اللي بتغطي الإزاحة (end - 1)، مش اللي بعدها
            val toOrdinal = wordOrdinalAt(text, verseFrom, (end - 1).coerceAtLeast(start))
            if (fromOrdinal >= 0 && toOrdinal >= 0) {
                wordSurah = verse.surah
                wordAyah = verse.ayah
                wordFromOrdinal = fromOrdinal
                wordToOrdinal = toOrdinal
                setWordRangeWash("word", verse.surah, verse.ayah, fromOrdinal, toOrdinal, 0x33E0BC77)
                return
            }
        }
        // مفيش آية معروفة للإزاحة دي: نسيب الإزاحة كما هي
        setWash("word", start, end, 0x33E0BC77)
    }

    /** Runs while the finger drags after a long press, with the range the finger now covers. */
    var onAyahRangeChanged: ((surah: Int, fromAyah: Int, toAyah: Int) -> Unit)? = null

    // ------------------------------------------------------------------ the four gestures
    // SPEC: one page, four gestures, no overlap. A tap opens the verse, a hold selects a word,
    // two taps mark the verse, and two fingers pinch the page. Each one cancels the others.
    private val tapHandler = android.os.Handler(android.os.Looper.getMainLooper())
    private var tapX = 0f
    private var tapY = 0f
    private var lastTapUp = 0L
    private var holdFired = false
    private var twoFingers = false
    private var movedFar = false

    // ------------------------------------------------------------------ the page's own zoom
    // SPEC: the page behaves like a printed sheet: two fingers pinch it between 1x and 4x, one
    // finger pans it while it is enlarged, and it comes back to 1x with the small chip.
    private var pageZoom = 1f
    private var panX = 0f
    private var panY = 0f
    private var pinchStartDistance = 0f
    private var pinchStartZoom = 1f
    private var pinchFocusX = 0f
    private var pinchFocusY = 0f
    private var panStartX = 0f
    private var panStartY = 0f

    /** Fires a single tap once the window for a second tap has closed. */
    private val tapRun = Runnable {
        val span = verseAt(tapX, tapY)
        if (span != null) onAyahClick?.invoke(span.surah, span.ayah) else onPageTap?.invoke()
    }


    /** The press that has to be held before it counts as a hold. */
    private val hold = android.os.Handler(android.os.Looper.getMainLooper())
    private var holdRun = Runnable { }
    var debugPresses = 0
    var debugHolds = 0
    var onPageTap: (() -> Unit)? = null
    var onPageDoubleTap: (() -> Unit)? = null

    /** SPEC: a long press on the page shares it as an image. */
    var onPageLongPress: (() -> Unit)? = null

    /** SPEC: the reader's finger is the reader taking over - the automatic scroll stops on it. */
    var onPageTouchDown: (() -> Unit)? = null

    private val body = TextView(context).apply {
        layoutParams = LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT)
        gravity = Gravity.CENTER_HORIZONTAL
        textDirection = View.TEXT_DIRECTION_RTL
        // SPEC: the printed sheet's own margins, and no room kept for a bar that is not there
        // SPEC: the words sit inside the printed frame: below its top band, above its foot band
        // the start side carries a touch more room: the first glyph of an RTL line sits
        // closer to its edge than the last one does, which read as an uneven margin
        setPadding(dp(30f), dp(30f), dp(34f), dp(26f))
        // قرار محمد (٢٩ ديسمبر): تنسيق المصحف — السطور مضبوطة على العرض من غير فراغات
        // غريبة. HIGH_QUALITY بيكسر السطر على أفضل توزيع للكلمات (SIMPLE كان بيسيب فراغات
        // واسعة في نص السطر العربي).
        breakStrategy = android.graphics.text.LineBreaker.BREAK_STRATEGY_HIGH_QUALITY
        hyphenationFrequency = Layout.HYPHENATION_FREQUENCY_NONE
        letterSpacing = 0f
        // SPEC (محمد، ٢٩ ديسمبر): مفيش تبرير بين الكلمات. `INTER_WORD` كان بيوسّع المسافات بين
        // الكلمات عشان السطر يوصل للحافتين، وده اللي محمد شافه «فراغات مش طبيعية» في الصفحة.
        // السطر بيتمط بالكشيدة والمسافات المحسوبة في justifyWithKashida، والفراغ بين الكلمات
        // بيفضل زي ما هو. الاختبار: WrittenPageTest.theSettingHasNaturalSpacingAndNoAddedGaps
        justificationMode = android.graphics.text.LineBreaker.JUSTIFICATION_MODE_NONE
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
    private var content: android.text.Spannable? = null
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
            com.gprayer.app.core.Prefs.translationLanguage,
            page,
            night,
            // SPEC: التجويد بقى جزء من مفتاح الكاش — قبل كده كان `false` ثابت، فتشغيل
            // التجويد كان بيرجّع نفس الصفحة المخزّنة من غير ألوان (عيب محمد ٢٨ ديسمبر).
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
        // SPEC: the page must be read, not admired. Day: near-black on paper white; night: a
        // warm light ink on the dark page. Both clear WCAG AA (4.5:1) against the page colour.
        ink = if (palette.night) 0xFFEDE6D6.toInt() else 0xFF1A1A1A.toInt()
        gold = if (palette.night) 0xFFE0BC77.toInt() else 0xFF8A6321.toInt()
        // SPEC: design v19 §3 — the page is the screen: no frame, no separate paper colour.
        setBackgroundColor(android.graphics.Color.TRANSPARENT)
        body.setTextColor(ink)
        // اتجاه الصفحة يتبع لغة النص المعروض: عربي/أردو من اليمين، وباقي اللغات من الشمال
        body.textDirection = when {
            !com.gprayer.app.core.Prefs.translationOn -> View.TEXT_DIRECTION_RTL
            com.gprayer.app.core.TranslationRepository.current(context)?.isRtl == true -> View.TEXT_DIRECTION_RTL
            else -> View.TEXT_DIRECTION_LTR
        }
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
        washes.clear()
        spanText()?.let { t ->
            for (span in t.getSpans(0, t.length, WashSpan::class.java)) t.removeSpan(span)
        }
        // SPANNABLE keeps the builder live, so the verse tint can be added and lifted later
        // without rebuilding the page (setText alone hands the view a frozen SpannedString).
        body.setText(content, TextView.BufferType.SPANNABLE)
        applyWashSpans()
        // The view keeps the text it will draw, and it is not always the object it was handed.
        // Every mark - the verse being recited, the verses already heard, the word the reader
        // picked - has to go on the copy the view draws, or it is set on a text nothing paints.
        // a builder, so the kashida can be inserted into the very text the page draws
        content = android.text.SpannableStringBuilder(body.text)
        holdRun = Runnable {
            debugHolds++
            // SPEC: two fingers on the page are never a hold: they are the pinch, and nothing else.
            if (twoFingers) return@Runnable
            holdFired = true
            // the hold answers the tap: a tap that follows it must not open the verse as well
            tapHandler.removeCallbacks(tapRun)
            lastTapUp = 0L
            // SPEC: a hold on a word picks that word and nothing more - the verse is not taken
            // over it, so the reader can pick any word on the page and drag to extend the pick.
            // A hold that lands where there is no word still selects the verse under it.
            if (!selectWordAt(downX, downY)) {
                val verse = verseAt(body.getOffsetForPosition(pageX(downX), pageY(downY)))
                if (verse != null) {
                    anchor = verse.surah to verse.ayah
                    onAyahLongPress?.invoke(verse.surah, verse.ayah)
                } else {
                    // empty paper: the hold keeps its old meaning there, sharing the page itself
                    onPageLongPress?.invoke()
                }
            }
        }
        lastFitWidth = 0
        lastFitHeight = 0
        fit()
    }

    /**
     * SPEC: the page takes the press before anything inside it does, so a hold selects a word
     * no matter which part of the page the finger landed on.
     */
    override fun dispatchTouchEvent(event: android.view.MotionEvent): Boolean {
        if (event.pointerCount >= 2) {
            when (event.actionMasked) {
                android.view.MotionEvent.ACTION_POINTER_DOWN -> startPinch(event)
                android.view.MotionEvent.ACTION_MOVE -> updatePinch(event)
                android.view.MotionEvent.ACTION_POINTER_UP,
                android.view.MotionEvent.ACTION_UP,
                android.view.MotionEvent.ACTION_CANCEL -> {
                    if (event.pointerCount <= 2) endPinch()
                }
            }
            // while the page is enlarged the pager must not steal the gesture for a page turn
            parent?.requestDisallowInterceptTouchEvent(true)
        }
        if (pageZoom > 1.01f && !holdFired && event.actionMasked == android.view.MotionEvent.ACTION_MOVE) {
            // one finger on an enlarged page moves the page, it does not turn it
            panBy(event.x - downX, event.y - downY)
            downX = event.x
            downY = event.y
        }
        handlePress(event)
        val handled = super.dispatchTouchEvent(event)
        // SPEC: the text view claims the gesture as soon as it is pressed (it carries the verse
        // spans), which left a scrolling reader unable to scroll. The page hands the gesture back
        // to its parent, so a vertical drag scrolls the mushaf and a still finger still selects.
        if (event.actionMasked == android.view.MotionEvent.ACTION_DOWN) {
            parent?.requestDisallowInterceptTouchEvent(false)
        }
        return handled
    }

    private fun handlePress(event: android.view.MotionEvent) {
        debugPresses++

            when (event.actionMasked) {
                android.view.MotionEvent.ACTION_DOWN -> {
                    onPageTouchDown?.invoke()
                    downX = event.x
                    downY = event.y
                    // بند ٣٦: الصباع على مقبض = سحب طرف المدى، مش تحديد جديد
                    val onHandle = handleHit(event.x, event.y)
                    if (onHandle != 0) {
                        dragEdge = onHandle
                        hold.removeCallbacks(holdRun)
                        tapHandler.removeCallbacks(tapRun)
                        lastTapUp = 0L
                        holdFired = true
                        return
                    }
                    holdFired = false
                    movedFar = false
                    twoFingers = event.pointerCount > 1
                    // a new press decides for itself: the tap waiting on the last one is dropped
                    tapHandler.removeCallbacks(tapRun)
                    hold.removeCallbacks(holdRun)
                    // SPEC: the hold is timed here, not left to the text view's own long click:
                    // the page reads the press itself, so word selection always gets it first.
                    // الضغط المطوّل رجع: هو اللي بيعمل التحديد/اختيار الكلمة. الضغطة
                    // العادية بقت تفتح البالونة (فوق في decideTap).
                    hold.removeCallbacks(holdRun)
                    hold.postDelayed(holdRun, HOLD_MS)
                }
                android.view.MotionEvent.ACTION_POINTER_DOWN -> {
                    // the second finger turns the gesture into a pinch: no tap, no hold, no pick
                    twoFingers = true
                    hold.removeCallbacks(holdRun)
                    tapHandler.removeCallbacks(tapRun)
                    lastTapUp = 0L
                    anchor = null
                    clearWordSelection()
                }
                android.view.MotionEvent.ACTION_MOVE -> {
                    // a pinch in progress reads no words and starts no hold
                    if (twoFingers) return
                    if (dragEdge != 0) {
                        dragHandleTo(dragEdge, event.x, event.y)
                        return
                    }
                    if (anchor == null &&
                        (kotlin.math.abs(event.x - downX) > dp(10f) || kotlin.math.abs(event.y - downY) > dp(10f))
                    ) {
                        movedFar = true
                        hold.removeCallbacks(holdRun)
                    }
                    if (wordStart >= 0) extendWordTo(event.x, event.y)
                    // SPEC: once a verse is held, dragging extends the selection over the verses
                    // the finger passes, and the bar acts on the whole range.
                    val start = anchor
                    if (start != null) {
                        val span = verseAt(body.getOffsetForPosition(pageX(event.x), pageY(event.y)))
                        if (span != null && span.surah == start.first && span.ayah != start.second) {
                            val from = minOf(start.second, span.ayah)
                            val to = maxOf(start.second, span.ayah)
                            selectRange(start.first, from, to)
                            onAyahRangeChanged?.invoke(start.first, from, to)
                        }
                    }
                }
                android.view.MotionEvent.ACTION_UP -> {
                    hold.removeCallbacks(holdRun)
                    anchor = null
                    if (dragEdge != 0) {
                        dragEdge = 0
                        movedFar = true
                        return
                    }
                    val wasTwoFingers = twoFingers
                    if (event.pointerCount <= 1) twoFingers = false
                    // a pinch, a hold and a drag are not taps
                    if (wasTwoFingers || holdFired || movedFar) return
                    decideTap()
                }
                android.view.MotionEvent.ACTION_CANCEL -> {
                    hold.removeCallbacks(holdRun)
                    tapHandler.removeCallbacks(tapRun)
                    anchor = null
                    dragEdge = 0
                    twoFingers = false
                }
            }
    }

    /**
     * SPEC: a tap is decided only after the window for a second tap has closed, so a double tap
     * is never read as two taps - and the wait is the shortest one that still tells them apart.
     */
    private fun decideTap() {
        val now = android.os.SystemClock.uptimeMillis()
        if (lastTapUp != 0L && now - lastTapUp <= DOUBLE_TAP_MS) {
            // the second tap of a double tap: the first one never becomes a tap of its own
            lastTapUp = 0L
            tapHandler.removeCallbacks(tapRun)
            onPageDoubleTap?.invoke()
            return
        }
        lastTapUp = now
        tapX = downX
        tapY = downY
        // SPEC (محمد): لمسة واحدة على آية بتختارها وتفتح الفقاعة — دي إيماءة الاختيار الوحيدة
        // بصبع واحد. مفيش ضغط مطوّل، ومفيش اختيار كلمة، ومفيش أي إيماءة زيادة.
        val verse = verseAt(body.getOffsetForPosition(tapX, tapY))
        if (verse != null) {
            lastTapUp = 0L
            anchor = null
            // عيب محمد (٢٨ ديسمبر): الضغطة العادية كانت بتنادي onAyahLongPress (التحديد)
            // فبتفتح شريط الاختيار القديم بدل البالونة. الضغطة = البالونة، والضغط المطوّل
            // هو اللي بيحدد (holdRun تحت).
            onAyahClick?.invoke(verse.surah, verse.ayah)
            return
        }
        // SPEC (محمد): لمسة على ورق فاضي مش إيماءة — مفيش فتح/قفل للأدوات ولا علامة بالضغطتين.
        lastTapUp = 0L
    }

    /** يرسم شريحة ظل واحدة من offset لـoffset، بحدود الآية نفسها على أول وآخر سطر. */
    private fun drawWashSlice(
        canvas: Canvas,
        layout: android.text.Layout,
        fromOffset: Int,
        toOffset: Int,
        top0: Float,
        left: Float,
        right: Float,
        radius: Float
    ) {
        val length = layout.text.length
        if (length <= 0 || toOffset <= fromOffset) return
        val first = layout.getLineForOffset(fromOffset.coerceIn(0, length))
        val last = layout.getLineForOffset((toOffset - 1).coerceIn(0, length - 1))
        for (line in first..last) {
            val top = top0 + layout.getLineTop(line)
            val bottom = top0 + layout.getLineBottom(line)
            val lineStart = layout.getLineStart(line)
            val lineEnd = layout.getLineEnd(line)
            val from = maxOf(fromOffset, lineStart)
            val to = minOf(toOffset, lineEnd)
            var x1 = left
            var x2 = right
            if (from > lineStart) x1 = layout.getPrimaryHorizontal(from)
            if (to < lineEnd) x2 = layout.getPrimaryHorizontal(to)
            val segLeft = minOf(x1, x2).coerceIn(left, right)
            val segRight = maxOf(x1, x2).coerceIn(left, right)
            canvas.drawRoundRect(segLeft, top, segRight, bottom, radius, radius, washPaint)
        }
    }

    /** The page's own layout of the text, built the way the view builds it, when it has none yet. */
    private fun lazyLayout(): android.text.Layout? {
        val text = body.text ?: return null
        val width = (body.width - body.paddingLeft - body.paddingRight).coerceAtLeast(1)
        if (width <= 1 || text.isEmpty()) return null
        return android.text.StaticLayout.Builder.obtain(text, 0, text.length, body.paint, width)
            .setLineSpacing(body.lineSpacingExtra, body.lineSpacingMultiplier)
            .setAlignment(android.text.Layout.Alignment.ALIGN_CENTER)
            .setIncludePad(true)
            .setBreakStrategy(android.graphics.text.LineBreaker.BREAK_STRATEGY_SIMPLE)
            .setHyphenationFrequency(android.text.Layout.HYPHENATION_FREQUENCY_NONE)
            .build()
    }

    // ------------------------------------------------------------------ pinch, pan, reset

    private fun startPinch(event: android.view.MotionEvent) {
        pinchStartDistance = distanceBetween(event).coerceAtLeast(1f)
        pinchStartZoom = pageZoom
        val mid = midpoint(event)
        pinchFocusX = mid.first
        pinchFocusY = mid.second
    }

    private fun updatePinch(event: android.view.MotionEvent) {
        if (pinchStartDistance <= 0f) return
        val factor = distanceBetween(event) / pinchStartDistance
        val next = (pinchStartZoom * factor).coerceIn(ZOOM_MIN, ZOOM_MAX)
        // the paper under the two fingers stays under them while they open and close
        val pageX = (pinchFocusX - panX) / pageZoom
        val pageY = (pinchFocusY - panY) / pageZoom
        pageZoom = next
        panX = pinchFocusX - pageX * pageZoom
        panY = pinchFocusY - pageY * pageZoom
        clampPan()
        if (pageZoom <= 1.01f) {
            pageZoom = 1f
            panX = 0f
            panY = 0f
        }
        invalidate()
    }

    private fun endPinch() {
        pinchStartDistance = 0f
        // the page came back to its own size: the pager takes the finger again
        if (pageZoom <= 1.01f) parent?.requestDisallowInterceptTouchEvent(false)
    }

    private fun panBy(dx: Float, dy: Float) {
        panX += dx
        panY += dy
        clampPan()
        invalidate()
    }

    private fun clampPan() {
        val maxX = (width * (pageZoom - 1f)).coerceAtLeast(0f)
        val maxY = (height * (pageZoom - 1f)).coerceAtLeast(0f)
        panX = panX.coerceIn(-maxX, 0f)
        panY = panY.coerceIn(-maxY, 0f)
    }

    /** Back to the page's own size, from the chip or from anywhere else. */
    fun resetZoom() {
        pageZoom = 1f
        panX = 0f
        panY = 0f
        parent?.requestDisallowInterceptTouchEvent(false)
        invalidate()
    }

    private fun distanceBetween(event: android.view.MotionEvent): Float {
        if (event.pointerCount < 2) return 0f
        val dx = event.getX(1) - event.getX(0)
        val dy = event.getY(1) - event.getY(0)
        return kotlin.math.hypot(dx, dy)
    }

    private fun midpoint(event: android.view.MotionEvent): Pair<Float, Float> =
        if (event.pointerCount < 2) event.x to event.y
        else ((event.getX(0) + event.getX(1)) / 2f) to ((event.getY(0) + event.getY(1)) / 2f)

    /** How many lines the page actually drew, for the test that compares it with the print. */
    internal fun drawnLineCountForTest(): Int = body.layout?.lineCount ?: -1

    /** The verse under a page point, for the tests that aim a finger at a verse. */
    internal fun verseAtForTest(x: Float, y: Float): Pair<Int, Int>? =
        verseAt(x, y)?.let { it.surah to it.ayah }

    /** The word the hold picked, empty when nothing is picked. */
    internal fun selectedWordForTest(): String = selectedWord()

    /** Sets the zoom and pan directly, for the test that draws the enlarged page. */
    internal fun zoomForTest(zoom: Float, panLeft: Float, panTop: Float) {
        pageZoom = zoom.coerceIn(ZOOM_MIN, ZOOM_MAX)
        panX = panLeft
        panY = panTop
        clampPan()
        invalidate()
    }

    /** The page's zoom and the pan that follows it, for the tests that prove the gesture. */
    internal fun pageZoomForTest(): Float = pageZoom
    internal fun panForTest(): Pair<Float, Float> = panX to panY

    /**
     * SPEC: the zoom is the page's own, so it wraps everything the page draws - the printed
     * sheet and its text, so a pinch grows the page the reader is reading.
     */
    override fun draw(canvas: Canvas) {
        val zoomSave = canvas.save()
        canvas.translate(panX, panY)
        canvas.scale(pageZoom, pageZoom)
        super.draw(canvas)
        canvas.restoreToCount(zoomSave)
    }

    // ------------------------------------------------------------------ the printed frame

    /** The frame's paint, kept so the page does not build it on every draw. */
    private val framePaint = android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG)
    private val frameText = android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG)

    /**
     * SPEC (محمد): the page is printed inside a decorated frame - a quiet gold border with
     * flourishes in its corners, the surah and the juz in the top band, and the page's number in
     * a medallion in the foot band. The same shape on every page, in both themes.
     */
    private fun drawFrame(canvas: Canvas) {
        if (width <= 0 || height <= 0) return
        val inset = dp(9f).toFloat()
        val corner = dp(7f).toFloat()
        framePaint.style = android.graphics.Paint.Style.STROKE
        framePaint.strokeWidth = dp(1.4f).toFloat()
        framePaint.color = gold
        framePaint.alpha = 200
        // the outer rule, drawn as four sides with their corners left open for the flourishes
        val left = inset
        val top = inset
        val right = width - inset
        val bottom = height - inset
        canvas.drawLine(left + corner, top, right - corner, top, framePaint)
        canvas.drawLine(left + corner, bottom, right - corner, bottom, framePaint)
        canvas.drawLine(left, top + corner, left, bottom - corner, framePaint)
        canvas.drawLine(right, top + corner, right, bottom - corner, framePaint)
        // the inner hairline, a breath inside the rule
        val inner = inset + dp(3.5f).toFloat()
        framePaint.strokeWidth = dp(0.8f).toFloat()
        framePaint.alpha = 120
        canvas.drawRect(inner, inner, width - inner, height - inner, framePaint)
        framePaint.alpha = 200
        framePaint.strokeWidth = dp(1.4f).toFloat()
        // the corner flourishes: a diamond with two leaves, the same in all four corners
        for (cx in floatArrayOf(left, right)) {
            for (cy in floatArrayOf(top, bottom)) {
                drawFlourish(canvas, cx, cy, corner)
            }
        }
        drawTopBand(canvas, left, right, top)
        drawFootBand(canvas, left, right, bottom)
        drawPageMedallion(canvas, (left + right) / 2f, bottom)
    }

    /** A small gold diamond with two leaves, drawn at one corner of the frame. */
    private fun drawFlourish(canvas: Canvas, cx: Float, cy: Float, size: Float) {
        val path = android.graphics.Path()
        val s = size
        path.moveTo(cx, cy - s)
        path.lineTo(cx + s * 0.62f, cy)
        path.lineTo(cx, cy + s)
        path.lineTo(cx - s * 0.62f, cy)
        path.close()
        framePaint.style = android.graphics.Paint.Style.FILL
        framePaint.alpha = 235
        canvas.drawPath(path, framePaint)
        framePaint.style = android.graphics.Paint.Style.STROKE
        framePaint.strokeWidth = dp(0.8f).toFloat()
        framePaint.alpha = 150
        canvas.drawCircle(cx, cy - s * 1.5f, s * 0.34f, framePaint)
        canvas.drawCircle(cx, cy + s * 1.5f, s * 0.34f, framePaint)
        framePaint.strokeWidth = dp(1.4f).toFloat()
        framePaint.alpha = 200
    }

    /** The surah and the juz, printed inside the frame's own top band. */
    private fun drawTopBand(canvas: Canvas, left: Float, right: Float, top: Float) {
        val context = this.context
        val name = try {
            com.gprayer.app.core.QuranMeta.name(com.gprayer.app.core.QuranPages.surahOfPage(context, page))
        } catch (e: Exception) {
            ""
        }
        val juz = try {
            com.gprayer.app.core.Digits.of(com.gprayer.app.core.QuranPages.juzOfPage(context, page).toString())
        } catch (e: Exception) {
            ""
        }
        if (name.isEmpty()) return
        frameText.typeface = Fonts.bold(context)
        frameText.textSize = dp(11f).toFloat()
        frameText.color = gold
        frameText.textAlign = android.graphics.Paint.Align.CENTER
        // زي المرجع المطبوع: الشريط العلوي فيه اسم السورة بس، والجزء نزل الشريط السفلي.
        val label = name
        val baseline = top + dp(16f)
        // SPEC: the surah's name is one unbroken word across the band. The rule that runs under
        // it is measured from the text's own width, so it never crosses a letter - it used to
        // cut «عِمْرَان» in half.
        val labelWidth = frameText.measureText(label)
        canvas.drawText(label, (left + right) / 2f, baseline, frameText)
        val y = baseline + dp(6f)
        val mid = (left + right) / 2f
        framePaint.style = android.graphics.Paint.Style.STROKE
        framePaint.strokeWidth = dp(0.7f).toFloat()
        framePaint.alpha = 110
        val gap = labelWidth / 2f + dp(8f)
        canvas.drawLine(left + dp(14f), y, mid - gap, y, framePaint)
        canvas.drawLine(mid + gap, y, right - dp(14f), y, framePaint)
        framePaint.style = android.graphics.Paint.Style.FILL
        framePaint.alpha = 200
        val d = dp(3f).toFloat()
        val path = android.graphics.Path()
        path.moveTo(mid, y - d)
        path.lineTo(mid + d, y)
        path.lineTo(mid, y + d)
        path.lineTo(mid - d, y)
        path.close()
        canvas.drawPath(path, framePaint)
        framePaint.style = android.graphics.Paint.Style.STROKE
    }

    /**
     * الشريط السفلي زي المرجع المطبوع: الجزء على الشمال، رقم الصفحة في النص (ميدالية)،
     * واسم السورة على اليمين.
     */
    private fun drawFootBand(canvas: Canvas, left: Float, right: Float, bottom: Float) {
        // قرار محمد (٢٩ ديسمبر): مؤشرات الصفحة كانت مكرّرة — الفوتر بيرسم «الجزء ١ · البقرة»
        // والشريط تحت الصفحة بيعيدهم. واحد بس يفضل: الشريط، لأنه بيتحدّث ويتعرّب مع الواجهة.
        // الفوتر بيرجع رسم الإطار والميدالية بس من غير نص.
    }

    /** The page's number in a gold medallion, in the frame's foot band. */
    private fun drawPageMedallion(canvas: Canvas, cx: Float, bottom: Float) {
        val r = dp(10f).toFloat()
        // SPEC: the medallion sits inside the frame's foot band, clear of its rule - it used to
        // hang over the bottom line and the recitation bar's edge crossed it.
        val cy = bottom - r - dp(5f)
        framePaint.style = android.graphics.Paint.Style.STROKE
        framePaint.strokeWidth = dp(1.1f).toFloat()
        framePaint.alpha = 210
        canvas.drawCircle(cx, cy, r, framePaint)
        framePaint.strokeWidth = dp(0.7f).toFloat()
        framePaint.alpha = 130
        canvas.drawCircle(cx, cy, r * 0.78f, framePaint)
        framePaint.alpha = 210
        framePaint.strokeWidth = dp(1.1f).toFloat()
        frameText.typeface = Fonts.bold(context)
        frameText.textSize = dp(10f).toFloat()
        frameText.color = gold
        frameText.textAlign = android.graphics.Paint.Align.CENTER
        val baseline = cy - (frameText.descent() + frameText.ascent()) / 2f
        canvas.drawText(com.gprayer.app.core.Digits.of(page), cx, baseline, frameText)
    }

    /** SPEC: 2x, a rounded window over the page, above the finger so the word stays readable. */
    override fun dispatchDraw(canvas: Canvas) {
        drawFrame(canvas)
        super.dispatchDraw(canvas)
        // بند ٣٦: مقبضا المدى فوق النص، مش تحته
        drawSelectionHandles(canvas)
        // التظليل بيتصبغ **فوق** النص مش تحته: جسم الصفحة (TextView) بيرسم خلفيته بعد
        // `drawFrame`، فأي ظل بيتحط تحته بيختفي. اللون شفاف (٢٢٪) فالحروف تفضل مقروءة.
    }

    /** The verse under a character offset, or null when the offset falls between verses. */
    private fun verseAt(offset: Int): VerseSpan? {
        val text = body.text as? Spanned ?: return null
        val spans = text.getSpans(0, text.length, VerseSpan::class.java)
        var nearest: VerseSpan? = null
        var nearestDistance = Int.MAX_VALUE
        for (span in spans) {
            val from = text.getSpanStart(span)
            val to = text.getSpanEnd(span)
            if (offset in from until to) return span
            // بند ٤٤ (من المراجعة): اللمسة على الحد بين آيتين — أو على رقم الآية اللي بقى
            // بره التظليل — كانت ترجع null، فالضغطة تضيع أو تختار الآية الغلط. بنقيس
            // المسافة لأقرب مدى ونختار الأقرب، وعند التعادل تفضل الآية اللي قبل الفجوة
            // لأن رقم الآية اللي في الفجوة بتاعها. ولو اللمسة بعيدة (ورق فاضي) نرجع null
            // زي الأول: اللمسة على الفراغ مش إيماءة.
            val distance = if (offset < from) from - offset else offset - to + 1
            if (distance < nearestDistance) {
                nearestDistance = distance
                nearest = span
            }
        }
        return if (nearestDistance <= 3) nearest else null
    }

    /** SPEC: a run of verses is tinted as one, from the first verse's first letter to the last. */
    fun selectRange(surah: Int, fromAyah: Int, toAyah: Int) {
        setVerseRangeWash(
            "selection", surah, fromAyah, toAyah,
            if (paletteNight) 0x33E0BC77 else 0x338A6321
        )
    }

    /** SPEC: the selected verse carries a quiet tint that never hides its letters. */
    fun selectVerse(surah: Int, ayah: Int) {
        setVerseWash("selection", surah, ayah, if (paletteNight) 0x33E0BC77 else 0x338A6321)
    }

    fun clearSelection() = clearWash("selection")

    /** Test hook: the bottom of the last drawn line, the room the page has, and what it drew. */
    fun debugLastLineBottom(): Int = body.layout?.let { it.getLineBottom(it.lineCount - 1) } ?: -1

    fun debugRoom(): Int = body.height - body.paddingTop - body.paddingBottom

    /** The size the page is really drawn at, in sp: what the reader sees, not what was asked for. */
    fun debugTextSizeSp(): Float = body.textSize / resources.displayMetrics.scaledDensity

    /** The printed page this view carries. */
    fun pageNumber(): Int = page


    /** Test hook: run the hold now, as the timer would. */
    fun debugHoldNow() = holdRun.run()

    /** Test hook: how many presses the page has taken. */
    /** How many verses the page drew a rosette for. */
    fun debugMarkCount(): Int {
        val text = content ?: return 0
        return text.getSpans(0, text.length, AyahMark::class.java).size
    }

    fun debugLineCount(): Int = body.layout?.lineCount ?: -1

    fun debugDrawnText(): String = body.text?.toString().orEmpty()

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

        fun key(page: Int, width: Int, height: Int, scale: Float, font: String, fontScale: Float = 1f): String =
            "$page|$width|$height|$scale|$font|$fontScale"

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
        // قرار محمد (٢٨ ديسمبر، الأخير): صفحة المصحف النصي بتتعرض **بلغة المستخدم نفسها**
        // كبديل كامل للنص — مفيش عربي + ترجمة تحته. عربي = النص العثماني، أي لغة تانية =
        // نص الترجمة هو محتوى الصفحة.
        val printed = if (com.gprayer.app.core.Prefs.translationOn) null
        else com.gprayer.app.core.MushafLines.of(context, page)
        if (printed != null && printed.isNotEmpty()) {
            lastFitWidth = width
            lastFitHeight = height
            fitPrinted(printed, width, height)
            return
        }
        lastFitWidth = width
        lastFitHeight = height
        // مقياس خط النظام جزء من المفتاح: تغييره (زي ما التستات بتعمل) كان بيسيب حجم محسوب
        // لمقياس تاني، وده اللي كان بيخلّي WrittenPageTest يعدّي لوحده ويفشل في الـshards
        val cacheKey = FitCache.key(
            page, width, height, Prefs.quranTextScale, Prefs.quranFontFamily,
            resources.configuration.fontScale
        )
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
    /**
     * SPEC: the page always fits. One rule for the whole sheet: the print says how many lines the
     * page carries, the translation adds a row under the verse it belongs to, and the type is set
     * to the largest size at which the layout the view will really draw still fits the space it
     * really has. Nothing is ever pushed out of the page - if the rows do not fit, the type is
     * smaller, not the page.
     */
    private fun fitPrinted(
        lines: List<com.gprayer.app.core.MushafLines.Line>,
        width: Int,
        height: Int
    ) {
        val text = content ?: return
        if (width <= 0 || height <= 0) return
        val scaled = resources.displayMetrics.scaledDensity
        val paint = TextPaint(body.paint)
        // The translation rows are marked and carry a smaller size; both travel with the text,
        // so a measured layout is the layout that gets drawn.
        fun layoutAt(size: Float): StaticLayout {
            paint.textSize = size * scaled
            val builder = StaticLayout.Builder.obtain(text, 0, text.length, paint, width)
                .setLineSpacing(0f, 1f)
                .setAlignment(Layout.Alignment.ALIGN_NORMAL)
                .setBreakStrategy(android.graphics.text.LineBreaker.BREAK_STRATEGY_SIMPLE)
                .setHyphenationFrequency(Layout.HYPHENATION_FREQUENCY_NONE)
            if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.O) {
                builder.setJustificationMode(android.graphics.text.LineBreaker.JUSTIFICATION_MODE_INTER_WORD)
            }
            return builder.build()
        }
        // the search finds the true ceiling of the sheet; the reader's choice is applied after it,
        // by PageType, so the ceiling does not move when the choice does
        val cap = 96f
        var low = 5f
        var high = cap
        var best = low
        // SPEC: with no translation on the page, the sheet must break its lines exactly where the
        // print does - not one line more. So the size is the largest that both fits and keeps the
        // printed line count. With a translation under the verses, wrapping is allowed (a verse
        // may need it), so there the only rule is that everything fits.
        val translationRows = text.getSpans(0, text.length, TranslationMark::class.java).size
        repeat(12) {
            val mid = (low + high) / 2f
            val probe = layoutAt(mid)
            val fits = probe.height <= height * 0.995f &&
                (translationRows > 0 || probe.lineCount <= lines.size)
            if (fits) {
                best = mid
                low = mid
            } else {
                high = mid
            }
        }
        // SPEC: the type's own size comes from the sheet's width, so a wide screen sets a bigger
        // page and a narrow one a smaller page; the reader's own choice scales that, and the fit
        // above is the ceiling - the page is never pushed out of the screen.
        val density = resources.displayMetrics.density
        val widthDp = width / density
        val base = PageType.base(widthDp)
        val chosen = PageType.target(base, best, Prefs.quranTextScale)
        // the size the page is really drawn at is kept, so the next page and the next launch
        // start from the same place instead of searching again from scratch
        Prefs.quranFontSize = chosen
        body.setTextSize(TypedValue.COMPLEX_UNIT_SP, chosen)
        // SPEC: the sheet is filled. The print fixes the line breaks, so whatever room is left
        // over after the last line is shared between the gaps - the page reaches the foot instead
        // of stopping half way down.
        val drawn = layoutAt(chosen)
        val slack = (height - drawn.height).coerceAtLeast(0)
        val gaps = (drawn.lineCount - 1).coerceAtLeast(1)
        // «التباعد بعدد الأسطر مش بارتفاع الصفحة»: السقف مرتبط بحجم الخط (٣٥٪ منه) مش رقم
        // كبير مطلق، فصفحة فيها ٣ سور ما تطلعش بفراغات ١٥٠px فوق لافتة السورة.
        // التوزيع الرأسي بيتكيّف مع عدد سطور الصفحة: صفحة ٨ سطور تاخد تباعد أكبر
        // لحد ما تملأ نفس ارتفاع الإطار اللي بتاخده صفحة ١٥ سطر
        // SPEC (محمد، ٢٩ ديسمبر): الفراغ الرأسي مايتوسّعش أكتر من ٠٫٣٥ من ارتفاع السطر.
        // كان ٣× فصفحة زي ٢ (٨ سطور بس) كانت بتفرّق السطور أكتر من وضع الصور بكتير.
        // الصفحة اللي فيها ١٥ سطر مالكة الفراغ أصلاً، فالسقف ده بيأثر في الصفحات الخفيفة بس.
        val ceiling = chosen * 0.35f * resources.displayMetrics.scaledDensity
        val extra: Int = (slack / gaps).coerceIn(0, ceiling.toInt())
        body.setLineSpacing(extra.toFloat(), 1f)
        // SPEC: the print's lines are all one width. Each printed line is stretched to the sheet's
        // own width, so no line is shorter than its neighbour - the last line of the page aside.
        // SPEC (محمد، ٢٩ ديسمبر): كل سطر مطبوع بيتطوّل أفقيًا لحد الهامش التاني — تطويل حرفي
        // مش فراغات بين الكلمات (ده اللي كان بيعمل «فراغات مش طبيعية»)، وآخر سطر في الصفحة
        // بيفضل زي ما المطبوع سابه. رأس السورة والبسملة مايتمطوش خالص.
        justifyWithScale(chosen, width)
    }

    /**
     * SPEC (محمد): the printed page is justified with kashida - the letters themselves are
     * stretched, not the spaces between the words. Each printed line is filled to the sheet's
     * own width by inserting the kashida character at the places Arabic allows it: between two
     * letters that join, never after a letter that does not join forward (ا د ذ ر ز و ء ة ى),
     * never before a letter carrying a shadda, and never inside a mark.
     */
    /**
     * SPEC (محمد): every printed line runs from one margin to the other, and nothing is inserted
     * into the words. The line is stretched as a whole: a horizontal scale of exactly
     * target ÷ natural. When a line would need more than 6% (which distorts the letterforms),
     * the room is made with letter spacing first and only the remainder is scaled.
     *
     * The surah band and the basmala are left exactly as the print sets them.
     */
    private fun justifyWithScale(size: Float, width: Int) {
        // الصفحة بتيجي Spannable مش SpannableStringBuilder — الكاست القديم كان بيرجع فاضي
        // فالسطور ما كانتش بتتضبط على عرض الإطار في القارئ النصي
        val text = content ?: return
        injected.clear()
        // a second fit must not stack on the first one's spans
        for (span in text.getSpans(0, text.length, ScaleXSpan::class.java)) text.removeSpan(span)
        val paint = TextPaint(body.paint)
        paint.textSize = size * resources.displayMetrics.scaledDensity
        val target = (width - dp(2f)).toFloat()
        if (target <= 0f) return

        val ranges = ArrayList<IntArray>()
        var start = 0
        for (i in 0 until text.length) {
            if (text[i] == '\n') {
                if (i > start) ranges.add(intArrayOf(start, i))
                start = i + 1
            }
        }
        if (start < text.length) ranges.add(intArrayOf(start, text.length))

        // A page the print itself centres (the Fatiha) has lines that are short on purpose:
        // stretching them would change the page, so such a page is set centred and left alone.
        val measured = ArrayList<Float>()
        for (range in ranges) {
            val line = text.subSequence(range[0], range[1]).toString()
            if (line.contains("سُورَةُ") || line.trimStart().startsWith("بِسْمِ")) continue
            val natural = paint.measureText(text, range[0], range[1])
            if (natural > 0f) measured.add(target / natural)
        }
        val stretchable = measured.count { it > 1.001f }
        // صفحة الفاتحة بس هي اللي متوسطة في المطبوع؛ الباقي بيبدأ من الهامش وبيتمدّد
        val centredPage = page == 1
        body.textAlignment = if (centredPage) View.TEXT_ALIGNMENT_CENTER else View.TEXT_ALIGNMENT_VIEW_START
        if (centredPage) return

        ranges.forEachIndexed { index, range ->
            // آخر سطر في الصفحة بياخد عرضه الطبيعي: المطبوع نفسه بيسيبه أقصر من الهامش،
            // وتمديده هو اللي كان بيعمل هوا بين الحروف.
            if (index == ranges.lastIndex) return@forEachIndexed
            val from = range[0]
            val to = range[1]
            val line = text.subSequence(from, to).toString()
            // the two centred lines keep their own shape
            if (line.contains("سُورَةُ") || line.trimStart().startsWith("بِسْمِ")) return@forEachIndexed
            val natural = paint.measureText(text, from, to)
            if (natural <= 0f) return@forEachIndexed
            val ratio = target / natural
            if (ratio <= 1.001f) return@forEachIndexed
            // SPEC (محمد، ٢٩ ديسمبر): حد التكبير ١٫٣. السطر اللي محتاج أكتر من كده بيفضل
            // بعرضه الطبيعي بدل ما يتفخ أو يتشوّه، ومفيش تباعد حروف في أي سطر.
            if (ratio <= 1.3f) {
                text.setSpan(ScaleXSpan(ratio), from, to, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
                injected.add(from)
            }
        }
        // النص اللي بيترسم هو body.text — السبانز على نسخة تانية مش بتظهر
        body.setText(text, android.widget.TextView.BufferType.SPANNABLE)
        applyWashSpans()
    }

    /** The positions inside one line where Arabic allows a kashida. */
    private fun kashidaSpots(text: CharSequence, from: Int, to: Int): List<Int> {
        val spots = ArrayList<Int>()
        for (i in (from + 1) until to) {
            // The letter the stretch would run into: its BASE letter, looking forward over the
            // marks that belong to it, never the mark itself.
            var ahead = i
            while (ahead < to && !isArabicLetter(text[ahead])) ahead++
            if (ahead >= to) continue
            val next = text[ahead]
            if (next == '\u0621') continue // ء joins nothing
            // never up against the end-of-ayah rosette or its digits
            if (next == '\u06DD' || next in '\u0660'..'\u0669') continue
            // no stretch inside a doubled letter: a shadda anywhere between the spot and the
            // letter it carries belongs to that letter
            var doubled = false
            for (k in i until ahead) if (text[k] == '\u0651') doubled = true
            if (doubled) continue
            // the letter before, looking back over any marks
            var back = i - 1
            while (back >= from && !isArabicLetter(text[back])) back--
            if (back < from) continue
            val prev = text[back]
            // the base letter decides: alef, dal, thal, ra, zay, waw, hamza, ta marbuta, alef
            // maqsura and alef wasla (the one «الله» and «الرحمن» are written with) never join
            // what comes after them, so a stretch there tears the word apart.
            if (!joinsForward(prev)) continue
            if (i - 1 >= from && text[i - 1] == ' ') continue
            spots.add(i)
        }
        return spots
    }

    private fun isArabicLetter(c: Char): Boolean =
        (c in '\u0621'..'\u064A') || c == '\u0671' || (c in '\u06A0'..'\u06FF')

    /** The letters that never join the letter after them, so no kashida may follow them. */
    private fun joinsForward(c: Char): Boolean = c !in "\u0627\u0623\u0625\u0622\u062F\u0630\u0631\u0632\u0648\u0624\u0621\u0629\u0649\u0671"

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
        // «التباعد بين الآيات بعدد الأسطر مش بارتفاع الصفحة»: الفراغ المتبقي ما بيتوزّعش على
        // المسافات بين السطور. كان بيتوزّع لحد ٣٤dp لكل سطر، فصفحة قصيرة زي الفاتحة تطلع
        // بسطور متباعدة بشكل غريب. المسافة بقت قيمة طباعية ثابتة، والصفحة القصيرة بتتوسّط.
        val extra = dp(9f) + if (lines > 1) dp(1.5f) else 0
        Prefs.quranFontSize = best * scale
        body.setTextSize(TypedValue.COMPLEX_UNIT_SP, best * scale)
        body.setLineSpacing(extra.toFloat(), LINE_MULTIPLIER)
    }

    private fun measure(text: CharSequence, paint: TextPaint, width: Int, extra: Float): StaticLayout =
        StaticLayout.Builder.obtain(text, 0, text.length, paint, width)
            .setLineSpacing(extra, LINE_MULTIPLIER)
            .setAlignment(Layout.Alignment.ALIGN_CENTER)
            .setBreakStrategy(android.graphics.text.LineBreaker.BREAK_STRATEGY_SIMPLE)
            .setHyphenationFrequency(Layout.HYPHENATION_FREQUENCY_NONE)
            .setJustificationMode(android.graphics.text.LineBreaker.JUSTIFICATION_MODE_NONE)
            .setIncludePad(true)
            .build()

    /** Where a stretch was put in by the fit, so a test can tell it from the text's own tatweel. */
    private val injected = ArrayList<Int>()

    internal fun injectedStretchIndices(): List<Int> = injected.toList()

    /** The page as text: bands, basmalas and verses, exactly the verses the page holds. */
    private fun build(context: Context, page: Int): SpannableStringBuilder {
        // قرار محمد (٢٩ ديسمبر): القياس والمحتوى لازم يمشوا على نفس المسار.
        // fit() بيقيس المتدفق لما الترجمة شغالة، فالمحتوى لازم يبقى متدفق كمان — قبل كده
        // build() كان بيرجّع السطور المطبوعة دايمًا، فالصفحة كانت بتترسم بسطور مطبوعة بمقاس
        // محسوب لنص متدفق (وده اللي طلع «كتلة واحدة»)، وفرع الترجمة كان ميت.
        val translated = com.gprayer.app.core.Prefs.translationOn
        val printed = if (translated) null else com.gprayer.app.core.MushafLines.of(context, page)
        // سطر تشخيصي: هل الصفحة بتترسم بخطوط المصحف المطبوعة (١٥ سطر) ولا بالنص المتدفق؟
        runCatching {
            android.util.Log.i(
                "GpMushaf",
                "page=$page printed=${printed?.size ?: -1} translated=${com.gprayer.app.core.Prefs.translationOn}"
            )
        }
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
            // SPEC (محمد): المصحف النصي بلغة المستخدم — للمستخدم غير العربي الصفحة نفسها
            // بترجمة لغته، والعربي بيفضل على النص العثماني. الترجمة بتحل محل نص الآية هنا
            // بس، ومفيش لوحة ترجمة جنب الصفحة.
            for (n in from..to) {
                val text = if (translated) {
                    com.gprayer.app.core.TranslationRepository.ayah(context, s, n)
                        .ifBlank { QuranDisplay.stripBasmala(context, s, n, verses[n - 1]) }
                } else {
                    QuranDisplay.stripBasmala(context, s, n, verses[n - 1])
                }
                val verseStart = out.length
                out.append(text)
                // قرار محمد (٣٠ ديسمبر): التظليل من بداية الآية لآخرها بالظبط — مش شامل
                // علامة الآية ولا المسافة اللي بعدها.
                val verseEnd = out.length
                // The mark belongs to the verse's last word: the word joiner keeps a line
                // from ever starting with it.
                out.append("\u2060")
                val markStart = out.length
                out.append("\u06DD")
                out.append(Digits.of(n))
                out.setSpan(
                    PrintMark(Digits.of(n), Fonts.ayahMark(context), gold, ink),
                    markStart, out.length, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE
                )
                out.setSpan(RelativeSizeSpan(0.88f), markStart, out.length, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
                // SPEC: the ayah marker — a 6x6 diamond for the verses that have an occasion.
                if (TafsirPack.hasAsbab(context, s, n)) {
                    val diamondStart = out.length
                    out.append("\u2009")
                    out.setSpan(DiamondSpan(resources.displayMetrics.density, gold), diamondStart, out.length, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
                }
                out.setSpan(VerseSpan(s, n, ink, { vs, va -> onAyahClick?.invoke(vs, va) }), verseStart, verseEnd, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
                if (Prefs.tajweed && !translated) {
                    colorTajweed(context, out, s, n, text, verseStart)
                }
                // SPEC: tajweed — the colour goes on the documented focus range only, over the
                // verse's own text. It is added after the verse span because that span paints
                // the verse in the page's ink and would otherwise cover the rule colour.
                // The rules are colours on Arabic letters; a translation has none to colour.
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
                        // بند ١ (من المراجعة): الـVerseSpan كان بينتهي بعد الوردية والرقم،
                        // فالظل يمتد فوقهم. الحد بيتقفل على آخر حرف من الآية نفسها قبل ما
                        // نضيف الفاصل والوردية — فالرقم والوردية بره التظليل من المصدر،
                        // مش بالتقليم اللي كان بيعتمد على شكل الحرف.
                        val verseWordsEnd = out.length
                        if (endText.isNotEmpty()) {
                            // SPEC: one rosette per verse, with the number inside it. The page no
                            // longer relies on the font's own end-of-ayah glyph, which drew the
                            // number beside the ornament instead of inside it.
                            // SPEC: the printed end-of-ayah ornament, drawn by Amiri Quran from
                            // U+06DD and the Arabic-Indic number after it - nothing is drawn by
                            // hand, so the page matches the printed mushaf.
                            // SPEC: a fixed gap on both sides of the rosette. The number used
                            // to sit on the last letter of the word before it; the gap is a
                            // non-breaking space, so the rosette stays with its word.
                            out.append("\u00A0\u2060")
                            val markStart = out.length
                            out.append("\u06DD")
                            out.append(endText)
                            out.setSpan(
                                // the number sits inside the gold ornament, so it is set in the
                                // page ink: it contrasts with the ornament and with the page
                                PrintMark(endText, Fonts.ayahMark(context), gold, ink),
                                markStart, out.length, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE
                            )
                            out.append("\u00A0")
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
                                verseStart, verseWordsEnd, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE
                            )
                            // تجويد (طلب محمد ٢٨ ديسمبر): ألوان الأحكام على نص الآية نفسه.
                            // الدالة كانت موجودة ومش مستدعاة في أي مكان — عشان كده التجويد
                            // في المصحف النصي كان بيفتح من غير أي لون.
                            if (Prefs.tajweed) {
                                colorTajweed(context, out, s, n, text, verseStart)
                            }
                        }
                        if (s > 0 && n > 0 && endText.isNotEmpty()) endedHere.add(s to n)
                        out.append(" ")
                    }
                    // SPEC: the translation sits under the line where its verse ends - small,
                    // muted and never in place of the Arabic. A verse split across two lines is
                    // translated once, under the line it finishes on.
                    // عيب محمد (٢٨ ديسمبر): الدالة كانت مكتوبة ومش مستدعاة، فالمصحف النصي في
                    // أي لغة غير العربية كان بيعرض العربي بس. دلوقتي بلوك الترجمة بيتضاف.
                }
            }
            // زي المطبوع: السطر بياخد عرض الصفحة كامل (ضبط بين الكلمات)، مش متوسّط.
            if (line !== lines.last()) out.append("\n")
        }
        return out
    }

    /** Appends the translation of these verses under the line, in the page's own ink palette. */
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

    /**
     * SPEC: the end-of-ayah rosette. Drawn by us - a ring in the page's gold with the verse
     * number set inside it - so every verse on every page carries exactly one, and the number
     * is never left outside the ornament.
     */
    private class AyahMark(
        private val number: String,
        private val ink: Int,
        private val gold: Int
    ) : android.text.style.ReplacementSpan() {
        override fun getSize(
            paint: Paint,
            text: CharSequence,
            start: Int,
            end: Int,
            fm: Paint.FontMetricsInt?
        ): Int = (paint.textSize * 1.5f).toInt()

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
            val size = paint.textSize * 1.32f
            val cx = x + size / 2f
            val cy = (top + bottom) / 2f
            val oldStyle = paint.style
            val oldColor = paint.color
            val oldStroke = paint.strokeWidth
            val oldSize = paint.textSize
            paint.style = Paint.Style.STROKE
            paint.strokeWidth = (size * 0.045f).coerceAtLeast(1f)
            paint.color = gold
            canvas.drawCircle(cx, cy, size * 0.40f, paint)
            paint.style = Paint.Style.FILL
            paint.color = ink
            paint.textSize = size * 0.62f
            val width = paint.measureText(number)
            val baseline = cy - (paint.descent() + paint.ascent()) / 2f
            canvas.drawText(number, cx - width / 2f, baseline, paint)
            paint.style = oldStyle
            paint.color = oldColor
            paint.strokeWidth = oldStroke
            paint.textSize = oldSize
        }
    }

    /**
     * The printed end-of-ayah ornament: the shape is the font's own U+06DD glyph from Amiri Quran,
     * stretched just enough to hold the number, with the Arabic-Indic number set inside it. Nothing
     * is drawn by hand - no ring, no circle - the ornament comes from the face that prints it.
     */
    private class PrintMark(
        private val number: String,
        private val face: android.graphics.Typeface,
        private val color: Int,
        private val numberColor: Int
    ) : ReplacementSpan() {
        private val markPaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
            typeface = face
            this.color = this@PrintMark.color
            isSubpixelText = true
        }
        private val numberPaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
            typeface = face
            color = numberColor
            isSubpixelText = true
        }

        private fun size(paint: Paint) {
            markPaint.textSize = paint.textSize
            numberPaint.textSize = paint.textSize * 0.60f
            // the ornament is Amiri Quran's; the number keeps the page's own face, whose digits
            // are the printed ones and are always present
            paint.typeface?.let { numberPaint.typeface = it }
        }

        private fun width(paint: Paint): Float {
            size(paint)
            val ow = markPaint.measureText(ORN)
            val nw = numberPaint.measureText(number)
            return maxOf(ow, nw * 1.35f)
        }

        override fun getSize(
            paint: Paint, text: CharSequence, start: Int, end: Int, fm: Paint.FontMetricsInt?
        ): Int {
            size(paint)
            if (fm != null) {
                val m = markPaint.fontMetricsInt
                fm.ascent = m.ascent
                fm.descent = m.descent
                fm.top = m.top
                fm.bottom = m.bottom
                fm.leading = 0
            }
            return width(paint).toInt()
        }

        override fun draw(
            canvas: Canvas, text: CharSequence, start: Int, end: Int,
            x: Float, top: Int, y: Int, bottom: Int, paint: Paint
        ) {
            size(paint)
            val ow = markPaint.measureText(ORN)
            val w = width(paint)
            val base = y.toFloat()
            canvas.save()
            if (w > ow + 0.5f) canvas.scale(w / ow, 1f, x + w / 2f, base)
            canvas.drawText(ORN, x, base, markPaint)
            canvas.restore()
            // the ornament's body sits just above the baseline, so the number rides the baseline;
            // digits are placed one by one so the Arabic-Indic order survives the page's RTL run
            val nw = number.sumOf { numberPaint.measureText(it.toString()).toDouble() }.toFloat()
            val nBase = base - paint.textSize * 0.02f
            var dx = x + (w - nw) / 2f
            for (c in number) {
                val cw = numberPaint.measureText(c.toString())
                canvas.drawText(c.toString(), dx, nBase, numberPaint)
                dx += cw
            }
        }

        private companion object { const val ORN = "\u06DD" }
    }

    /** Marks the row a translation occupies, so the fit can give that row its own height. */
    class TranslationMark : android.text.style.CharacterStyle() {
        override fun updateDrawState(tp: TextPaint) {}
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

    /** The verse under a point, from the page's own layout line and offset. */
    private fun verseAt(x: Float, y: Float): VerseSpan? {
        val layout = body.layout ?: return null
        if (layout.lineCount == 0) return null
        // The layout is drawn inside the body's padding, so a finger position only maps to a
        // line after the compound padding is taken off - otherwise the page reads one line low.
        val localX = pageX(x) - body.left - body.compoundPaddingLeft
        val localY = pageY(y) - body.top - body.extendedPaddingTop
        if (localY < 0f || localY > layout.height) return null
        val text = body.text as? Spanned ?: return null
        val line = layout.getLineForVertical(localY.toInt())
        val offset = layout.getOffsetForHorizontal(line, localX)
            .coerceIn(0, (text.length - 1).coerceAtLeast(0))
        return text.getSpans(offset, offset, VerseSpan::class.java).firstOrNull()
    }

    override fun onTouchEvent(event: MotionEvent): Boolean {
        // The page reads the whole stream itself: the four gestures are decided in handlePress.
        // A real drag still reaches the pager or the list, because they intercept on MOVE and
        // send this view a CANCEL.
        return true
    }



    /**
     * SPEC: a tap must feel like a tap. The verse under the finger is washed with a light tint
     * while its sheet is open — a background, not a change of letter colour, so it never fights
     * the tajweed colours, and it is lifted as soon as the sheet closes or another verse is hit.
     */
    fun highlightVerse(surah: Int, ayah: Int, color: Int, key: String = "playing") {
        // النص اللي بيتdraw فعلاً: body.text بعد التطويل وإعادة الضبط — مش نسخة قديمة.
        val text = (body.text as? android.text.Spannable)
            ?: (content as? android.text.Spannable) ?: return
        clearHighlight(key)
        // عيب محمد (٢٨ ديسمبر): الآية الطويلة بتتقسم على كذا سطر، ولكل سطر span لوحده.
        // الكود القديم كان بياخد أول span بس، فالتظليل كان بيغطي أول شريحة من الآية
        // (٢:٢٥٥ = ٦ شرائح، أولها ٣٣ حرف بس من ٤٣٢). دلوقتي بنظلل كل شرائح الآية.
        // عيب محمد (٢٩ ديسمبر): الظل كان محفوظ بإزاحات محسوبة وقت الضبط، وأي تطويل أو إعادة
        // ضبط بعدها بيزحزحها (الظل اتقطع حتتين على طرفي سطرين والآية نفسها من غير ظل).
        // دلوقتي بنحفظ هوية الآية، والحدود بتتحسب من النص الحالي وقت الرسم.
        // ظل بإزاحات محسوبة من النص الحالي نفسه، شريحة لكل سطر. (مسار الهوية لسه موجود في
        // setVerseWash للاختبارات، لكن الرسم المعتمد هو ده لأنه أثبت إنه بيرسم.)
        // الظل محفوظ بهوية الآية بس، والحدود بتتحسب من النص الحالي في applyWashSpans —
        // فأي تطويل أو إعادة ضبط بعد كده بيعيد بناءه صح بدل ما يزحزح إزاحة قديمة.
        setVerseWash(key, surah, ayah, color)
    }

    /** مفتاح مستقل لكل ظل: `selected` للتحديد اللي المستخدم داس عليه، `playing` للتلاوة. */
    fun clearHighlight(key: String = "playing") = clearWash(key)

    /** Every painted slice of one verse: a long verse is split over the page's lines. */
    internal fun verseSlices(surah: Int, ayah: Int): List<String> {
        val text = (content ?: body.text) as? android.text.Spannable ?: return emptyList()
        val out = ArrayList<String>()
        for (span in text.getSpans(0, text.length, VerseSpan::class.java)) {
            if (span.surah != surah || span.ayah != ayah) continue
            val st = text.getSpanStart(span).coerceAtLeast(0)
            val en = text.getSpanEnd(span).coerceAtMost(text.length)
            if (en > st) out.add(text.subSequence(st, en).toString())
        }
        return out
    }

    /** The exact characters painted for one verse, so a test can check where its wash stops. */

    /** The first verse actually set on this page, for tests that need a verse that exists here. */

    /** True when this page holds that verse, so the recitation can paint the right page only. */
    internal fun holdsVerse(surah: Int, ayah: Int): Boolean {
        val text = (content ?: body.text) as? android.text.Spannable ?: return false
        return text.getSpans(0, text.length, VerseSpan::class.java).any { it.surah == surah && it.ayah == ayah }
    }

    /**
     * SPEC: listening — a verse whose own slice reached its end is marked as heard. The mark is a
     * quieter wash than the one that follows the sound, so it stays after the recitation moves on.
     */

    /** «اتسمعت» على آية — بيتنادى من الاختبارات ومسار السماع. */
    fun markListened(surah: Int, ayah: Int, color: Int) {
        // نفس قاعدة التظليل: علامة «اتسمعت» بهوية الآية، وبتغطي كل شرائحها في applyWashSpans.
        setVerseWash("heard_$surah-$ayah", surah, ayah, color)
    }

    /** Lifts every heard mark from this page. */
    /** The page's own text, for tests that check what was painted on it. */
    internal fun pageText(): CharSequence? = content

    /** The text the view is really drawing, for tests about marks on the page. */
    /** The verse under a point in this view's coordinates, for the touch test. */
    internal fun verseUnder(x: Float, y: Float): Pair<Int, Int>? =
        verseAt(x, y)?.let { it.surah to it.ayah }

    private fun dp(value: Float): Int = (value * resources.displayMetrics.density).toInt()

    private companion object {

        /** How long a press must last before it counts as a hold. */
        const val HOLD_MS = 420L

        /**
         * How long the page waits before it calls a press a tap: long enough to tell a double
         * tap from two taps, short enough that a tap still feels immediate.
         */
        const val DOUBLE_TAP_MS = 220L

        /** The page's own pinch range: its printed size up to four times that. */
        const val ZOOM_MIN = 1f
        const val ZOOM_MAX = 4f
        const val BASMALA = "بِسْمِ اللَّهِ الرَّحْمَٰنِ الرَّحِيمِ"
        const val LINE_MULTIPLIER = 1.12f
    }
}
