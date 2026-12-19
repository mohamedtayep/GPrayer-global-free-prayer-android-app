package com.gprayer.app.ui.views

import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.text.Layout
import android.text.SpannableStringBuilder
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
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import androidx.core.content.ContextCompat
import com.gprayer.app.R
import com.gprayer.app.core.Digits
import com.gprayer.app.core.Fonts
import com.gprayer.app.core.MushafStyle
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
    var onPageTap: (() -> Unit)? = null
    var onPageDoubleTap: (() -> Unit)? = null

    /** SPEC: a long press on the page shares it as an image. */
    var onPageLongPress: (() -> Unit)? = null

    /** SPEC: a pinch on the page changes the reading size, the way a pinch changes a map. */
    var onPinch: ((Float) -> Unit)? = null

    /**
     * SPEC: the user's decision (19 Dec) - a long press on a verse opens that verse's own menu
     * (copy, copy the translation, copy both, share). A long press that lands between verses
     * still shares the page.
     */
    var onAyahLongPress: ((surah: Int, ayah: Int) -> Unit)? = null

    /** SPEC: pinch-to-zoom - the reader holds the page turn while the fingers are down. */
    var onZoomStart: (() -> Unit)? = null

    /** The size the fingers settled on, so the reader can store it as its own setting. */
    var onZoom: ((Float) -> Unit)? = null

    /** A finger on the page: the reader stops whatever it was scrolling by itself. */
    var onTouchDown: (() -> Unit)? = null

    /**
     * SPEC: a sideways fling on the page turns it. The page scrolls down now, so the list under
     * it never sees a horizontal drag: the page reads the swipe itself and asks the reader.
     */
    var onPageSwipe: ((Int) -> Unit)? = null


    private val body = SelectableText(context) { copySelection(it) }.apply {
        layoutParams = LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT)
        gravity = Gravity.CENTER_HORIZONTAL
        textDirection = View.TEXT_DIRECTION_RTL
        setPadding(dp(20f), dp(72f), dp(20f), dp(86f))
        breakStrategy = Layout.BREAK_STRATEGY_SIMPLE
        hyphenationFrequency = Layout.HYPHENATION_FREQUENCY_NONE
        letterSpacing = 0f
        if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.O) {
            justificationMode = Layout.JUSTIFICATION_MODE_NONE
        }
    }

    // SPEC: the sheet is fitted to the screen at 100%. A larger size is a bigger page than the
    // screen, so it scrolls - the one thing it must never do is cut its last line.
    private val pageScroll = ScrollView(context).apply {
        layoutParams = LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT)
        isFillViewport = false
    }

    private val number = TextView(context).apply {
        layoutParams = LayoutParams(
            LayoutParams.WRAP_CONTENT,
            LayoutParams.WRAP_CONTENT,
            Gravity.BOTTOM or Gravity.CENTER_HORIZONTAL
        )
        gravity = Gravity.CENTER
        setPadding(0, 0, 0, dp(4f))
    }

    /**
     * SPEC: the user's decision (19 Dec) - the reader keeps the printed page's own frame: a gold
     * hairline just inside the edge, a fainter one inside it, an ornament turned into each of the
     * four corners, and the page's number in a capsule that sits on the foot rule.
     */
    private val framePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE }
    private val fillPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL }
    private val ruleRect = RectF()
    private var cornerArt: android.graphics.drawable.Drawable? = null

    private var page = 0
    private var paletteNight = true
    private var ink = 0
    private var gold = 0
    private var paper = 0
    /** The page's number as the frame measures it: built once per page, never per frame. */
    private var numberLabel = ""
    private var content: SpannableStringBuilder? = null
    private var lastFitWidth = 0
    private var lastFitHeight = 0
    /** The size the page's fit last settled on, so a pinch re-applies it without a new search. */
    private var fittedSize = 0f
    /** The size on screen right now: the reader's setting, or the live value under two fingers. */
    private var viewScale = 1f

    // SPEC: the user's decision (19 Dec) - with a translation on, the page is read verse by
    // verse. Each ayah is its own block: the Arabic whole, its translation under it, each in
    // its own size. The printed page is one sheet fitted to the screen, so anything added to
    // it used to shrink the Arabic and cut its last lines; a column is never cut.
    private val scroll = ScrollView(context).apply {
        layoutParams = LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT)
        isFillViewport = false
        visibility = View.GONE
    }
    private val column = LinearLayout(context).apply {
        orientation = LinearLayout.VERTICAL
        // SPEC: the same margin the printed page keeps, so the frame's rules never run under a
        // verse and the translation's column sits inside the same page as the Arabic does.
        setPadding(dp(16f), dp(12f), dp(16f), dp(12f))
    }
    private var verseRows: List<VerseRow> = emptyList()
    private var highlightRow: View? = null
    private val heardRows = ArrayList<VerseRow>()

    init {
        pageScroll.addView(body)
        addView(pageScroll)
        scroll.addView(column)
        addView(scroll)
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

        /** The interface language the stored pages were built in. */
        private var language = ""

        /**
         * SPEC: a page carries its surah's name, so a change of interface language makes every
         * stored page stale. The cache is static and outlives the activity that a language change
         * recreates, so it is emptied here the first time a page is asked for in the new language.
         */
        @Synchronized
        fun sync(tag: String) {
            if (tag == language) return
            language = tag
            entries.clear()
        }

        fun key(context: Context, page: Int, night: Boolean): String = listOf(
            page,
            night,
            language,
            Prefs.tajweed,
            Prefs.quranFontFamily,
            Prefs.quranTextScale,
            Prefs.quranRiwaya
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
        PageTextCache.sync(com.gprayer.app.core.LocaleHelper.tag())
        val cached = PageTextCache.get(context, page, paletteNight)
        if (cached != null) return android.text.SpannableStringBuilder(cached)
        val built = build(context, page)
        PageTextCache.put(context, page, paletteNight, android.text.SpannableStringBuilder(built))
        return built
    }

    fun setPage(context: Context, page: Int, palette: Palette) {
        // A page that is turned, or rebuilt, is not the page a selection was made on.
        if (isFreeSelecting) setFreeSelection(false)
        // The page reads the reader's size and font settings, so prefs must be up first.
        Prefs.init(context)
        this.page = page
        paletteNight = palette.night
        ink = if (palette.night) 0xFFF1E6CE.toInt() else 0xFF2B2118.toInt()
        // SPEC: one gold, from one resource, on both sheets (see MushafStyle).
        gold = MushafStyle.gold(context)
        paper = MushafStyle.paper(context, palette.night)
        // SPEC: design v19 §3 — the page is the screen: no frame, no separate paper colour.
        setBackgroundColor(android.graphics.Color.TRANSPARENT)
        body.setTextColor(ink)
        body.typeface = Fonts.mushaf(context)
        body.setTextSize(TypedValue.COMPLEX_UNIT_SP, 16f)
        body.setLineSpacing(dp(9f).toFloat(), LINE_MULTIPLIER)
        // SPEC: edge to edge - the frame and the text both start below the system's status bar,
        // so no line of the page is ever drawn under it.
        applyPagePadding()
        number.setTextColor(ink)
        number.typeface = Fonts.bold(context)
        number.textSize = 11f
        number.text = Digits.of(page)
        // SPEC: the frame draws every time the page does; the string it measures is kept, not
        // built again on every frame.
        numberLabel = Digits.of(page)
        content = pageText(context, page)
        viewScale = Prefs.quranTextScale
        // The old page's marks die with the old text; the new page starts unmarked.
        heardSpans.clear()
        heardRows.clear()
        highlight = null
        highlightRow = null
        lastFitWidth = 0
        lastFitHeight = 0
        if (Prefs.translationOn || Prefs.translationPrimary) {
            body.setText("")
            body.visibility = View.GONE
            scroll.visibility = View.VISIBLE
            buildVerseColumn(context, page)
        } else {
            verseRows = emptyList()
            column.removeAllViews()
            scroll.visibility = View.GONE
            body.visibility = View.VISIBLE
            // SPANNABLE keeps the builder live, so the verse tint can be added and lifted later
            // without rebuilding the page (setText alone hands the view a frozen SpannedString).
            body.setText(content, TextView.BufferType.SPANNABLE)
            fit()
        }
    }



    override fun dispatchDraw(canvas: Canvas) {
        if (gold != 0 && width > 0 && height > 0) {
            drawFrame(canvas)
            drawCorners(canvas)
            drawNumberTab(canvas)
        }
        super.dispatchDraw(canvas)
    }

    /** The frame's rule stands this far in from the page's sides and foot. */
    private fun frameInset(): Float = dp(7f).toFloat()

    /** The head rule stands under the system's bar, so the bar never cuts it. */
    private fun frameTop(): Float = statusInset() + frameInset()

    /**
     * SPEC: the printed sheet's frame - a rule at the edge and a quieter one inside it, so the
     * page reads as a page and not as a screen. It is drawn before the children, so no verse is
     * ever covered, and every measurement comes from the view's own size.
     */
    private fun drawFrame(canvas: Canvas) {
        val o = frameInset()
        val top = frameTop()
        val bottom = height - o
        if (bottom - top < dp(40f)) return
        val r = dp(12f).toFloat()
        framePaint.color = (gold and 0x00FFFFFF) or 0x59000000
        framePaint.strokeWidth = dp(2.4f).toFloat().coerceAtLeast(2f)
        ruleRect.set(o, top, width - o, bottom)
        canvas.drawRoundRect(ruleRect, r, r, framePaint)
        val i = dp(3.5f).toFloat()
        framePaint.color = (gold and 0x00FFFFFF) or 0x2E000000
        framePaint.strokeWidth = dp(1.2f).toFloat().coerceAtLeast(1f)
        ruleRect.set(o + i, top + i, width - o - i, bottom - i)
        canvas.drawRoundRect(ruleRect, (r - dp(3f)).coerceAtLeast(1f), (r - dp(3f)).coerceAtLeast(1f), framePaint)
    }

    /** The printed frame's own corners: one vector turned into each of the four. */
    private fun drawCorners(canvas: Canvas) {
        val art = cornerArt
            ?: ContextCompat.getDrawable(context, R.drawable.reader_corner_ornament)?.also { cornerArt = it }
            ?: return
        val size = dp(44f)
        val o = frameInset().toInt()
        val top = frameTop().toInt()
        val xs = intArrayOf(o, width - o, width - o, o)
        val ys = intArrayOf(top, top, height - o, height - o)
        for (k in 0 until 4) {
            canvas.save()
            canvas.rotate(k * 90f, xs[k].toFloat(), ys[k].toFloat())
            art.setBounds(xs[k], ys[k], xs[k] + size, ys[k] + size)
            art.draw(canvas)
            canvas.restore()
        }
    }

    /** The page's number, set into a capsule that sits on the frame's foot rule. */
    private fun drawNumberTab(canvas: Canvas) {
        if (numberLabel.isEmpty()) return
        val cx = width / 2f
        val cy = height - dp(10f).toFloat()
        val textWidth = number.paint.measureText(numberLabel)
        val half = kotlin.math.max(dp(22f).toFloat(), textWidth / 2f + dp(9f).toFloat())
        val h = dp(10f).toFloat()
        ruleRect.set(cx - half, cy - h, cx + half, cy + h)
        fillPaint.color = paper
        canvas.drawRoundRect(ruleRect, h, h, fillPaint)
        framePaint.color = gold
        framePaint.strokeWidth = dp(1f).toFloat().coerceAtLeast(1f)
        canvas.drawRoundRect(ruleRect, h, h, framePaint)
    }

    /** The top of the system's bars, as the last inset pass reported it; -1 until one arrives. */
    private var lastTopInset = -1

    /**
     * The height the system's status bar takes at the top of the screen, in pixels.
     *
     * SPEC: the reader is edge to edge, so this number is only known once the view is attached -
     * after the page has already been built. The last inset pass is kept, and the page re-reads it
     * instead of the value the first measure happened to see.
     */
    private fun statusInset(): Int {
        if (lastTopInset >= 0) return lastTopInset
        return androidx.core.view.ViewCompat.getRootWindowInsets(this)
            ?.getInsets(androidx.core.view.WindowInsetsCompat.Type.systemBars())?.top ?: 0
    }

    /**
     * SPEC: the page's own padding stands on the status bar's height, and it was read once. When
     * the insets arrive - on first attach, on a rotation, on a split screen - the padding is
     * applied again and the fit is dropped so the page fills the sheet it now has.
     */
    override fun onApplyWindowInsets(insets: android.view.WindowInsets): android.view.WindowInsets {
        val bars = androidx.core.view.WindowInsetsCompat.toWindowInsetsCompat(insets)
            .getInsets(androidx.core.view.WindowInsetsCompat.Type.systemBars())
        if (bars.top != lastTopInset) {
            lastTopInset = bars.top
            lastFitWidth = 0
            lastFitHeight = 0
            applyPagePadding()
            requestLayout()
            invalidate()
        }
        return super.onApplyWindowInsets(insets)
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

        fun key(page: Int, width: Int, height: Int, font: String): String =
            "$page|$width|$height|$font"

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

    /**
     * SPEC: the user's decision (19 Dec) - no frame at all. The page keeps only the margin a page
     * needs: 16dp at the sides and 12dp at the foot, and at the head the reader's own row (44dp)
     * plus 12dp, so the first line never runs under the buttons. Every dp taken back here is a dp
     * the page's own fit turns into a larger line.
     */
    private fun pageSide(): Int = dp(20f)

    private fun pageTop(): Int = statusInset() + dp(72f)

    private fun pageBottom(): Int = dp(86f)

    /** The widest the verse column may run: on a tablet the printed page keeps its own width. */
    private fun columnCap(): Int = dp(440f)

    private fun applyPagePadding() {
        if (width <= 0) return
        val extra = ((width - columnCap()) / 2).coerceAtLeast(0)
        val side = pageSide() + extra
        val top = pageTop()
        val bottom = pageBottom()
        if (body.paddingLeft == side && body.paddingTop == top && body.paddingBottom == bottom) return
        body.setPadding(side, top, side, bottom)
        column.setPadding(side, top, side, bottom)
        lastFitWidth = 0
        lastFitHeight = 0
    }

    private fun fit() {
        applyPagePadding()
        // The verse column sets its own sizes; the sheet's fit belongs to the printed page.
        if (scroll.visibility == View.VISIBLE) return
        val text = content ?: return
        val width = pageScroll.width - body.paddingLeft - body.paddingRight
        val height = pageScroll.height - body.paddingTop - body.paddingBottom
        if (width <= 0 || height <= 0) return
        if (width == lastFitWidth && height == lastFitHeight && fittedSize > 0f) return
        lastFitWidth = width
        lastFitHeight = height
        val cacheKey = FitCache.key(page, width, height, Prefs.quranFontFamily)
        val known = FitCache.get(cacheKey)
        if (known != null) {
            applyFit(known)
            return
        }
        val paint = TextPaint(body.paint)
        val scaled = resources.displayMetrics.scaledDensity
        var low = 7f
        var high = 34f
        var best = low
        // SPEC: the search finds the size at which this page's own verses exactly fill the sheet
        // at 100%; the reader's size setting then scales that, and anything past the screen
        // scrolls instead of being cut.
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
        // SPEC: nothing on this screen is set under 11sp. A page whose natural fit would be
        // smaller keeps 11sp and scrolls instead of shrinking under the reader's eyes.
        if (best < MIN_SP) best = MIN_SP
        FitCache.put(cacheKey, best)
        applyFit(best)
    }

    /** Puts a known size on the page: the same steps the search ends with, without the search. */
    private fun applyFit(best: Float) {
        fittedSize = best
        val text = content ?: return
        val width = pageScroll.width - body.paddingLeft - body.paddingRight
        val height = pageScroll.height - body.paddingTop - body.paddingBottom
        if (width <= 0 || height <= 0) return
        val paint = TextPaint(body.paint)
        val scaled = resources.displayMetrics.scaledDensity
        // SPEC: reader v19 - the page fills by default; the sheet's size control and a pinch scale
        // it. The fitted size is this screen's own, so a small screen starts from a smaller size
        // and the same setting lands proportionally smaller there: the largest step never asks a
        // small screen for a page it cannot hold, and anything past the screen scrolls instead of
        // being cut. No size under 11sp is ever set, whatever the setting says.
        val size = (best * viewScale).coerceAtLeast(MIN_SP)
        // The gap between the lines grows with the text; a fixed gap would crowd a big page.
        val gap = dp(9f) * (size / best).coerceIn(1f, Prefs.QURAN_SCALE_MAX)
        paint.textSize = size * scaled
        val probe = measure(text, paint, width, gap)
        // Whatever room is left over is shared between the lines, so the page's own verses
        // fill the sheet the way the printed page does instead of stopping half way down.
        // The probe is measured at the gap that will be set, and only the room actually left
        // over is handed back to the lines: a page that no longer fits keeps its own gap and
        // scrolls, so it is never cut at the bottom.
        val lines = probe.lineCount.coerceAtLeast(1)
        val slack = (height - probe.height).coerceAtLeast(0)
        val extra = if (probe.height <= height && lines > 1) {
            gap + (slack.toFloat() / (lines - 1)).coerceIn(0f, dp(12f).toFloat())
        } else {
            gap
        }
        body.setTextSize(TypedValue.COMPLEX_UNIT_SP, size)
        body.setLineSpacing(extra, LINE_MULTIPLIER)
    }

    /**
     * SPEC: pinch-to-zoom - the page takes the size the fingers give it, and the reader stores
     * the result when the gesture ends. Nothing is rebuilt mid-gesture: the sizes are set on the
     * views already on screen.
     */
    fun setScale(scale: Float) {
        viewScale = scale.coerceIn(Prefs.QURAN_SCALE_MIN, Prefs.QURAN_SCALE_MAX)
        if (scroll.visibility == View.VISIBLE) {
            for (row in verseRows) {
                row.arabic.setTextSize(TypedValue.COMPLEX_UNIT_SP, arabicSp())
                row.translation?.setTextSize(TypedValue.COMPLEX_UNIT_SP, translationSp())
            }
            column.requestLayout()
        } else if (fittedSize > 0f) {
            applyFit(fittedSize)
        } else {
            fit()
        }
    }

    /**
     * SPEC: the user's request (19 Dec) - free selection: the system's own handles on the page's
     * text, so the reader takes the words they want and nothing else. It is off until it is asked
     * for from the verse's menu: while it is on, the page's own gestures - the tap, the swipe,
     * the pinch - stand aside and the text has the finger; the moment it is off they all come
     * back, because the page goes back to the text it was drawn from.
     */
    var isFreeSelecting: Boolean = false
        private set

    /** The views a selection may live in: the printed page's text, or the column's own views. */
    private val armed = ArrayList<SelectableText>()
    private var selectionBar: android.view.ActionMode? = null

    fun setFreeSelection(on: Boolean, surah: Int = -1, ayah: Int = -1) {
        if (on == isFreeSelecting) return
        isFreeSelecting = on
        // A pinch that was in flight when the mode changed must not stay half open.
        zooming = false
        if (!on) {
            leaveSelection()
            return
        }
        val inColumn = scroll.visibility == View.VISIBLE
        if (inColumn) {
            for (row in verseRows) {
                // The block's own tap and long press belong to the page, not to the selection.
                row.block.isClickable = false
                row.block.isLongClickable = false
                (row.arabic as? SelectableText)?.let { arm(it) }
                (row.translation as? SelectableText)?.let { arm(it) }
            }
        } else {
            arm(body)
        }
        // The verse the menu was opened on is selected at once, so the handles and the copy bar
        // are there the moment the mode is on; a touch anywhere else picks other words.
        val view: SelectableText? = if (inColumn) {
            (verseRows.firstOrNull { it.surah == surah && it.ayah == ayah }?.arabic as? SelectableText)
                ?: armed.firstOrNull()
        } else {
            body
        }
        if (view == null) return
        val range = (view.text as? Spanned)?.let {
            if (inColumn) verseBodyRange(it) else verseRangeOf(it, surah, ayah)
        }
        selectIn(view, range)
        // Posted: the menu that asked for the mode is still closing, and an action bar that
        // arrives while a dialog is leaving would be torn down with it.
        post { if (isFreeSelecting) startSelectionBar(view) }
    }

    /** The selection is the one thing the mode exists for, so it starts with the verse in it. */
    private fun selectIn(view: SelectableText, range: IntRange?) {
        view.post {
            if (!isFreeSelecting) return@post
            val text = view.text as? android.text.Spannable ?: return@post
            val from = (range?.first ?: 0).coerceIn(0, text.length)
            val to = ((range?.last ?: (text.length - 1)) + 1).coerceIn(from, text.length)
            if (to <= from) return@post
            android.text.Selection.setSelection(text, from, to)
            view.requestFocus()
            view.invalidate()
        }
    }

    /** Copy, share and done, over the words the reader picked and nothing else. */
    private fun startSelectionBar(view: SelectableText) {
        selectionBar?.finish()
        selectionBar = view.startActionMode(object : android.view.ActionMode.Callback {
            override fun onCreateActionMode(mode: android.view.ActionMode, menu: android.view.Menu): Boolean {
                menu.add(android.view.Menu.NONE, ID_COPY, 0, R.string.reader_select_copy)
                menu.add(android.view.Menu.NONE, ID_SHARE, 1, R.string.reader_action_share)
                menu.add(android.view.Menu.NONE, ID_DONE, 2, R.string.done)
                return true
            }

            override fun onPrepareActionMode(mode: android.view.ActionMode, menu: android.view.Menu): Boolean = false

            override fun onActionItemClicked(mode: android.view.ActionMode, item: android.view.MenuItem): Boolean = when (item.itemId) {
                ID_COPY -> { copySelection(view); true }
                ID_SHARE -> { shareSelection(view); true }
                ID_DONE -> {
                    view.post { setFreeSelection(false) }
                    true
                }
                else -> false
            }

            override fun onDestroyActionMode(mode: android.view.ActionMode) {
                if (selectionBar === mode) selectionBar = null
            }
        })
    }

    private fun arm(view: SelectableText) {
        // A selectable text view is focusable in touch mode on its own: that is what lets the
        // handles take the finger.
        view.original = view.text
        view.setTextIsSelectable(true)
        armed.add(view)
    }

    private fun leaveSelection() {
        selectionBar?.finish()
        selectionBar = null
        for (view in armed) {
            (view.text as? android.text.Spannable)?.let { android.text.Selection.removeSelection(it) }
            view.setTextIsSelectable(false)
            // A selectable text view keeps an editable copy of what it draws, and that copy is
            // not guaranteed to carry the verse's own spans. The exact text the view was given
            // goes back in - on the page and on every block of the column alike - so a tap on a
            // verse still opens it and its colours are still its own.
            view.original?.let { view.setText(it, TextView.BufferType.SPANNABLE) }
            view.original = null
            view.clearFocus()
        }
        armed.clear()
        for (row in verseRows) {
            row.block.isClickable = true
            row.block.isLongClickable = true
        }
        requestLayout()
        invalidate()
    }

    /** True while a run of the page's own characters is actually selected. */
    private fun hasSelection(): Boolean {
        for (view in armed) {
            val text = view.text ?: continue
            val start = android.text.Selection.getSelectionStart(text)
            val end = android.text.Selection.getSelectionEnd(text)
            if (start in 0 until end) return true
        }
        return false
    }

    /**
     * SPEC: the copy is the reader's words, clean: the surah's band, the ayah's mark and its
     * number are drawn inside the same run of characters, so they are lifted out here rather
     * than pasted along with the verse.
     */
    private fun selectedClean(view: SelectableText): String {
        val text = view.text as? Spanned ?: return ""
        val start = android.text.Selection.getSelectionStart(text)
        val end = android.text.Selection.getSelectionEnd(text)
        val from = minOf(start, end)
        val to = maxOf(start, end)
        if (from < 0 || to <= from) return ""
        val skip = skipRangesOf(text)
        val out = StringBuilder(to - from)
        for (i in from until to) {
            if (skip.any { i >= it.first && i <= it.last }) continue
            out.append(text[i])
        }
        return out.toString().trim()
    }

    /** The ranges of [text] that are ornament: the surah's band, and each verse's mark and number. */
    private fun skipRangesOf(text: Spanned): List<IntRange> {
        val out = ArrayList<IntRange>()
        var i = 0
        while (i < text.length) {
            if (text[i] == '\u06DD') {
                var start = i
                while (start > 0 && (text[start - 1] == '\u2060' || text[start - 1] == '\u200F')) start--
                var end = i + 1
                while (end < text.length && Character.isDigit(text[end])) end++
                out.add(start until end)
                i = end
            } else {
                i++
            }
        }
        return out
    }

    /** The characters of one verse on the printed page, without its mark. */
    private fun verseRangeOf(text: Spanned, surah: Int, ayah: Int): IntRange? {
        for (span in text.getSpans(0, text.length, VerseSpan::class.java)) {
            if (span.surah != surah || span.ayah != ayah) continue
            val start = text.getSpanStart(span)
            val end = text.getSpanEnd(span)
            if (start in 0 until end) return start until end
        }
        return null
    }

    /** The characters of one verse's own view in the column, without its mark. */
    private fun verseBodyRange(text: Spanned): IntRange? {
        var end = text.length
        for (range in skipRangesOf(text)) end = minOf(end, range.first)
        return if (end > 0) 0 until end else null
    }

    private fun copySelection(view: SelectableText): Boolean {
        val clean = selectedClean(view)
        if (clean.isEmpty()) return false
        val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as? android.content.ClipboardManager
            ?: return false
        clipboard.setPrimaryClip(android.content.ClipData.newPlainText(context.getString(R.string.app_name), clean))
        android.widget.Toast.makeText(context, R.string.copied, android.widget.Toast.LENGTH_SHORT).show()
        return true
    }

    private fun shareSelection(view: SelectableText): Boolean {
        val clean = selectedClean(view)
        if (clean.isEmpty()) return false
        val send = android.content.Intent(android.content.Intent.ACTION_SEND).apply {
            type = "text/plain"
            putExtra(android.content.Intent.EXTRA_TEXT, clean)
        }
        context.startActivity(android.content.Intent.createChooser(send, context.getString(R.string.reader_action_share)))
        return true
    }

    /**
     * SPEC: the user's request (19 Dec) - the page shared as a picture is the whole page: every
     * verse, the frame, the number, in both reading modes, at twice the screen's density. It is
     * drawn by a page of its own at the height it really needs, so the part that scrolls off the
     * screen is in the picture too, and the reader's own page is never disturbed.
     */
    fun snapshot(
        palette: Palette,
        paper: Int,
        scale: Float = 2f,
        drawHeader: ((Canvas, Float, Int) -> Unit)? = null
    ): android.graphics.Bitmap? {
        val pageWidth = width
        val screenHeight = height
        if (pageWidth <= 0 || screenHeight <= 0) return null
        return try {
            val shot = WrittenPageView(context)
            shot.setPage(context, page, palette)
            val exactWidth = MeasureSpec.makeMeasureSpec(pageWidth, MeasureSpec.EXACTLY)
            // First at the height the reader's page has, so the fit is the one they are looking at...
            shot.measure(exactWidth, MeasureSpec.makeMeasureSpec(screenHeight, MeasureSpec.EXACTLY))
            shot.layout(0, 0, pageWidth, screenHeight)
            shot.fit()
            // ...then as tall as the page really is, so nothing is left out of the picture.
            shot.measure(exactWidth, MeasureSpec.makeMeasureSpec(0, MeasureSpec.UNSPECIFIED))
            val full = shot.measuredHeight
            if (full <= 0) return null
            shot.layout(0, 0, pageWidth, full)
            // SPEC: one bitmap from end to end - the header band and the page share it. A second
            // copy of a long page is exactly what runs a phone out of memory at the moment the
            // picture is needed. The budget is the heap the app was really given, not a number
            // picked here: a quarter of it leaves room for the page itself and the encoder.
            val budget = (Runtime.getRuntime().maxMemory() / 4L)
                .coerceIn(8L * 1024 * 1024, 64L * 1024 * 1024)
            val density = resources.displayMetrics.density
            var factor = scale.coerceIn(0.5f, 3f)
            var header = if (drawHeader != null) (34 * density * factor).toInt() else 0
            while (factor > 0.5f &&
                (pageWidth * factor).toLong() * ((full * factor).toLong() + header) * 4L > budget
            ) {
                factor -= 0.1f
                header = if (drawHeader != null) (34 * density * factor).toInt() else 0
            }
            val bitmap = android.graphics.Bitmap.createBitmap(
                (pageWidth * factor).toInt(),
                (full * factor).toInt() + header,
                android.graphics.Bitmap.Config.ARGB_8888
            )
            val canvas = Canvas(bitmap)
            canvas.drawColor(palette.bgDeep)
            canvas.save()
            canvas.translate(0f, header.toFloat())
            canvas.scale(factor, factor)
            canvas.drawColor(paper)
            shot.draw(canvas)
            canvas.restore()
            drawHeader?.invoke(canvas, factor, header)
            bitmap
        } catch (e: OutOfMemoryError) {
            // A page too big for this phone is a message, never a crash.
            null
        } catch (e: RuntimeException) {
            null
        }
    }

    /** One verse's block in the column: the Arabic, its translation, and the row that holds them. */
    private class VerseRow(
        val surah: Int,
        val ayah: Int,
        val block: View,
        val arabic: TextView,
        val translation: TextView?
    )

    /** The Arabic size in sp: the reader's size setting, times any pinch in progress. */
    private fun arabicSp(): Float = (ARABIC_SP * viewScale).coerceIn(14f, 34f)

    /** The translation is always a step smaller than the Arabic, and never below the readable floor. */
    private fun translationSp(): Float = (arabicSp() * 0.66f).coerceIn(TRANSLATION_MIN_SP, 20f)

    private fun fill(): LinearLayout.LayoutParams = LinearLayout.LayoutParams(
        LayoutParams.MATCH_PARENT,
        LayoutParams.WRAP_CONTENT
    )

    /**
     * The page as a column of verses, used while a translation is on: one block per ayah, the
     * Arabic whole above, the translation whole below. Every block is a view of its own, so a
     * verse is never cut and a translation never runs into the Arabic.
     */
    private fun buildVerseColumn(context: Context, page: Int) {
        column.removeAllViews()
        val rows = ArrayList<VerseRow>()
        val range = QuranPages.rangeOf(context, page)
        if (range != null) {
            val first = range.first
            val last = range.second
            val info = com.gprayer.app.core.TranslationRepository.current(context)
            for (s in first.first..last.first) {
                val verses = try {
                    QuranDisplay.surah(context, s)
                } catch (e: Exception) {
                    emptyList()
                }
                if (verses.isEmpty()) continue
                var from = if (s == first.first) first.second else 1
                val to = if (s == last.first) last.second.coerceAtMost(verses.size) else verses.size
                if (from > to) continue
                if (from == 1) {
                    column.addView(surahHeader(context, s))
                    if (s != 9) {
                        val basmalaView = basmalaRow(context)
                        // In al-Fatiha the basmala is verse one, so it is a verse block like any
                        // other: its translation sits under it and a tap opens that verse.
                        if (s == 1) {
                            val (block, translation) = verseBlock(context, 1, 1, BASMALA, info, basmalaView)
                            column.addView(block)
                            rows.add(VerseRow(1, 1, block, basmalaView, translation))
                            if (from < 2) from = 2
                        } else {
                            column.addView(basmalaView)
                        }
                    }
                }
                for (n in from..to) {
                    val arabic = QuranDisplay.stripBasmala(context, s, n, verses[n - 1])
                    if (arabic.isBlank()) continue
                    val arabicView = verseArabicView(context, s, n, arabic)
                    val (block, translation) = verseBlock(context, s, n, arabic, info, arabicView)
                    column.addView(block)
                    rows.add(VerseRow(s, n, block, arabicView, translation))
                }
            }
        }
        verseRows = rows
        column.requestLayout()
    }

    /** One verse's Arabic, set whole in the mushaf font, with its mark and its tajweed colours. */
    private fun verseArabicView(context: Context, surah: Int, ayah: Int, arabic: String): SelectableText =
        SelectableText(context) { copySelection(it) }.apply {
            text = verseMark(context, surah, ayah, arabic)
            typeface = Fonts.mushaf(context)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, arabicSp())
            setTextColor(ink)
            gravity = Gravity.CENTER
            textDirection = View.TEXT_DIRECTION_RTL
            breakStrategy = Layout.BREAK_STRATEGY_SIMPLE
            hyphenationFrequency = Layout.HYPHENATION_FREQUENCY_NONE
            setLineSpacing(dp(7f).toFloat(), 1.20f)
            layoutParams = fill()
        }

    /**
     * One verse's block: the Arabic above, its translation under it, and the row that takes the
     * tap. The translation is a view of its own in its own size, never a run of the Arabic text.
     */
    private fun verseBlock(
        context: Context,
        surah: Int,
        ayah: Int,
        arabic: String,
        info: com.gprayer.app.core.TranslationInfo?,
        arabicView: TextView
    ): Pair<LinearLayout, TextView?> {
        val block = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            layoutParams = fill()
            setPadding(dp(2f), dp(10f), dp(2f), dp(10f))
            isClickable = true
            isFocusable = true
            setOnClickListener { onAyahClick?.invoke(surah, ayah) }
            setOnLongClickListener {
                onAyahLongPress?.invoke(surah, ayah)
                true
            }
        }
        block.addView(arabicView)
        var translationView: TextView? = null
        val words = com.gprayer.app.core.TranslationRepository.ayah(context, surah, ayah)
        if (words.isNotBlank() && words != arabic) {
            val rtl = info?.isRtl == true
            translationView = SelectableText(context) { copySelection(it) }.apply {
                text = words
                setTextSize(TypedValue.COMPLEX_UNIT_SP, translationSp())
                setTextColor((ink and 0x00FFFFFF) or 0xCC000000.toInt())
                textDirection = if (rtl) View.TEXT_DIRECTION_RTL else View.TEXT_DIRECTION_LTR
                gravity = if (rtl) Gravity.END else Gravity.START
                setPadding(dp(4f), dp(7f), dp(4f), 0)
                setLineSpacing(dp(3f).toFloat(), 1.30f)
                layoutParams = fill()
            }
            Fonts.body(translationView, context)
            block.addView(translationView)
        }
        return block to translationView
    }

    /** The surah's own name, in the same cartouche the printed page's band carries it in. */
    private fun surahHeader(context: Context, surah: Int): View = TextView(context).apply {
        val label = context.getString(R.string.surah_band, QuranMeta.name(surah))
        val marked = SpannableStringBuilder(label)
        // SPEC: the user's decision (19 Dec) - the name is a plain centred line, no cartouche.
        marked.setSpan(ForegroundColorSpan(ink), 0, marked.length, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
        text = marked
        typeface = Fonts.bold(context)
        setTextSize(TypedValue.COMPLEX_UNIT_SP, (arabicSp() * 0.85f).coerceAtLeast(15f))
        setTextColor(ink)
        gravity = Gravity.CENTER
        textDirection = View.TEXT_DIRECTION_RTL
        setPadding(0, dp(12f), 0, dp(6f))
        layoutParams = fill()
    }

    /** The basmala that opens a surah. */
    private fun basmalaRow(context: Context): SelectableText =
        SelectableText(context) { copySelection(it) }.apply {
        text = BASMALA
        typeface = Fonts.mushaf(context)
        setTextSize(TypedValue.COMPLEX_UNIT_SP, arabicSp() * 0.92f)
        setTextColor(gold)
        gravity = Gravity.CENTER
        textDirection = View.TEXT_DIRECTION_RTL
        setPadding(0, 0, 0, dp(8f))
        layoutParams = fill()
    }

    /** The verse's Arabic with its end-of-ayah mark, and the tajweed colours when they are on. */
    private fun verseMark(context: Context, surah: Int, ayah: Int, arabic: String): CharSequence {
        val out = SpannableStringBuilder(arabic)
        out.append("\u2060\u200F\u06DD")
        val markStart = out.length - 3
        out.append(Digits.of(ayah))
        out.setSpan(RelativeSizeSpan(0.82f), markStart, out.length, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
        if (Prefs.tajweed) colorTajweed(context, out, surah, ayah, arabic, 0)
        return out
    }

    /**
     * SPEC: one finger event is read exactly once. The page is a scroll view inside a scroll view,
     * so a touch could reach the detectors twice - once through a child's touch listener and once
     * through this view's own onTouchEvent - and a long press opened the verse menu twice while a
     * single drag turned two pages. dispatchTouchEvent is the one door every event comes through,
     * before the tree decides which child consumes it.
     */
    override fun dispatchTouchEvent(event: MotionEvent): Boolean {
        // SPEC: free selection - while the reader is picking words the page's own gestures stand
        // aside: no tap, no swipe, no pinch. They come back the moment the mode is off.
        if (isFreeSelecting) {
            val handled = super.dispatchTouchEvent(event)
            if (event.actionMasked == MotionEvent.ACTION_UP && !hasSelection()) {
                // A touch that leaves nothing selected is the reader stepping out of the mode.
                post { if (isFreeSelecting) setFreeSelection(false) }
            }
            return handled
        }
        feed(event)
        return super.dispatchTouchEvent(event)
    }

    /** The one read of one event: the bars, the taps, the swipes and the pinch. */
    private fun feed(event: MotionEvent) {
        if (event.actionMasked == MotionEvent.ACTION_DOWN) onTouchDown?.invoke()
        if (!zooming) {
            gestures.onTouchEvent(event)
            swipes.onTouchEvent(event)
        }
        zoomer.onTouchEvent(event)
        // SPEC: a gesture the system takes away - the shade pulled down, a call, another window
        // taking the finger - never reaches onScaleEnd. Left alone, the pinch would stay open and
        // the page turn would stay held for good, so its end is called here.
        if (zooming && (event.actionMasked == MotionEvent.ACTION_CANCEL ||
                event.actionMasked == MotionEvent.ACTION_UP)
        ) {
            zooming = false
            onZoom?.invoke(viewScale)
        }
    }

    private var zooming = false

    /**
     * SPEC: pinch-to-zoom - two fingers on the page change its size while they move, and the
     * reader is told the size they settled on. The page itself is never rebuilt mid-gesture.
     */
    private val zoomer = android.view.ScaleGestureDetector(
        context,
        object : android.view.ScaleGestureDetector.SimpleOnScaleGestureListener() {
            override fun onScaleBegin(detector: android.view.ScaleGestureDetector): Boolean {
                zooming = true
                onZoomStart?.invoke()
                return true
            }

            override fun onScale(detector: android.view.ScaleGestureDetector): Boolean {
                setScale(viewScale * detector.scaleFactor)
                return true
            }

            override fun onScaleEnd(detector: android.view.ScaleGestureDetector) {
                zooming = false
                onZoom?.invoke(viewScale)
            }
        }
    )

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
    internal fun build(context: Context, page: Int): SpannableStringBuilder {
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
            // SPEC: the user's decision (19 Dec) - this text is the Arabic page, and nothing
            // else. A translation never enters it: it is drawn as its own block under its verse
            // (see buildVerseColumn), because one fitted sheet cannot hold both without
            // shrinking the Arabic and cutting its last lines.
            for (n in from..to) {
                val arabic = QuranDisplay.stripBasmala(context, s, n, verses[n - 1])
                val verseStart = out.length
                out.append(arabic)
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
                // SPEC: the ayah's mark stays the page's ink. Gold on cream paper reads at
                // 3.2:1, under the 4.5:1 a small number needs, so the gold is left to the frame.
                // SPEC: tajweed — the colour goes on the documented focus range only, over the
                // verse's own text. It is added after the verse span because that span paints
                // the verse in the page's ink and would otherwise cover the rule colour.
                // The rules are colours on Arabic letters, so only the Arabic is coloured.
                if (Prefs.tajweed) colorTajweed(context, out, s, n, arabic, verseStart)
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
        // SPEC: the user's decision (19 Dec) - the band runs the width of the page, from the frame
        // to the frame, its ends pointed, a second rule inside it and a diamond at each end, and
        // the surah's name set in the frame's own gold.
        out.setSpan(
            BandSpan(resources.displayMetrics.density, gold, dp(150f).toFloat()),
            start, out.length, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE
        )
        out.setSpan(ForegroundColorSpan(gold), start, out.length, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
        out.setSpan(RelativeSizeSpan(0.82f), start, out.length, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
        out.setSpan(
            AlignmentSpan.Standard(Layout.Alignment.ALIGN_CENTER),
            start, out.length, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE
        )
    }

    /**
     * SPEC: the user's decision (19 Dec) - the printed band the surah's name sits in: it runs from
     * the frame to the frame, its ends come to a point, a second rule runs inside it, and a small
     * diamond sits at each end of the name. Plain class, not an inner one, for the same reason the
     * page's marks are: a cached page must not hold the view it was built for.
     */
    private class BandSpan(
        private val density: Float,
        private val gold: Int,
        private val side: Float
    ) : LineBackgroundSpan {
        private fun dp(value: Float): Int = (value * density).toInt()
        private val stroke = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            strokeWidth = density
        }
        private val fill = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL }
        private val path = android.graphics.Path()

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
            val inset = dp(1f).toFloat()
            val trim = ((bottom - top) * 0.30f).coerceAtLeast(dp(2f).toFloat())
            val rect = RectF(left - side + inset, top + trim, right + side - inset, bottom - trim)
            val minHeight = dp(30f).toFloat()
            if (rect.height() < minHeight) {
                val middle = rect.centerY()
                rect.top = middle - minHeight / 2f
                rect.bottom = middle + minHeight / 2f
            }
            fill.color = (gold and 0x00FFFFFF) or 0x1F000000
            stroke.color = gold
            stroke.strokeWidth = density
            cartouche(canvas, rect, dp(9f).toFloat(), fill, stroke)
            val inner = RectF(
                rect.left + dp(3f), rect.top + dp(2.5f), rect.right - dp(3f), rect.bottom - dp(2.5f)
            )
            stroke.strokeWidth = (density * 0.6f).coerceAtLeast(0.6f)
            if (inner.width() > dp(8f) && inner.height() > 0f) {
                cartouche(canvas, inner, dp(6f).toFloat(), null, stroke)
            }
            stroke.strokeWidth = density
            val size = dp(3.2f).toFloat()
            for (cx in floatArrayOf(rect.left + dp(7f), rect.right - dp(7f))) {
                val cy = rect.centerY()
                path.reset()
                path.moveTo(cx, cy - size)
                path.lineTo(cx + size, cy)
                path.lineTo(cx, cy + size)
                path.lineTo(cx - size, cy)
                path.close()
                canvas.drawPath(path, fill)
                canvas.drawPath(path, stroke)
            }
        }

        /** A band whose two ends meet in a point, as the printed cartouche is drawn. */
        private fun cartouche(canvas: Canvas, rect: RectF, tipWanted: Float, fillPaint: Paint?, strokePaint: Paint) {
            if (rect.width() <= 0f || rect.height() <= 0f) return
            val tip = minOf(tipWanted, rect.width() * 0.2f, rect.height() * 0.9f)
            if (tip <= 0f) return
            path.reset()
            path.moveTo(rect.left + tip, rect.top)
            path.lineTo(rect.right - tip, rect.top)
            path.quadTo(rect.right + tip * 0.4f, rect.centerY(), rect.right - tip, rect.bottom)
            path.lineTo(rect.left + tip, rect.bottom)
            path.quadTo(rect.left - tip * 0.4f, rect.centerY(), rect.left + tip, rect.top)
            path.close()
            if (fillPaint != null) canvas.drawPath(path, fillPaint)
            canvas.drawPath(path, strokePaint)
        }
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
            if (span != null) {
                onAyahClick?.invoke(span.surah, span.ayah)
            } else if (verseRowAt(e) == null) {
                // A tap on a verse block is the block's own click; only the empty page is ours.
                onPageTap?.invoke()
            }
            return true
        }

        override fun onDoubleTap(e: MotionEvent): Boolean {
            onPageDoubleTap?.invoke()
            return true
        }

        override fun onLongPress(e: MotionEvent) {
            val span = verseAt(e.x, e.y)
            if (span != null) {
                onAyahLongPress?.invoke(span.surah, span.ayah)
            } else if (verseRowAt(e) == null) {
                // The block under the finger has its own long press; the page only takes the rest.
                onPageLongPress?.invoke()
            }
        }
    })

    /** A sideways fling: right to left is the next page, left to right the one before it. */
    private val swipes = GestureDetector(context, object : GestureDetector.SimpleOnGestureListener() {
        override fun onDown(e: MotionEvent): Boolean = false

        override fun onFling(from: MotionEvent?, to: MotionEvent, vx: Float, vy: Float): Boolean {
            if (from == null) return false
            val dx = to.x - from.x
            val dy = to.y - from.y
            if (Math.abs(dx) < dp(56f) || Math.abs(dx) < Math.abs(dy) * 1.4f) return false
            onPageSwipe?.invoke(if (dx < 0) 1 else -1)
            return true
        }
    })

    /**
     * The verse block under a finger in the verse column, so a tap or a long press that belongs to
     * a block is not also read as one on the page. The column is a scrolling child, so the test is
     * made in screen coordinates.
     */
    private fun verseRowAt(event: MotionEvent): VerseRow? {
        if (scroll.visibility != View.VISIBLE) return null
        val spot = IntArray(2)
        for (row in verseRows) {
            row.block.getLocationOnScreen(spot)
            val left = spot[0]
            val top = spot[1]
            if (event.rawX >= left && event.rawX <= left + row.block.width &&
                event.rawY >= top && event.rawY <= top + row.block.height
            ) {
                return row
            }
        }
        return null
    }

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

    private val pinch = android.view.ScaleGestureDetector(context, object : android.view.ScaleGestureDetector.SimpleOnScaleGestureListener() {
        override fun onScale(detector: android.view.ScaleGestureDetector): Boolean {
            onPinch?.invoke(detector.scaleFactor)
            return true
        }
    })

    override fun onTouchEvent(event: MotionEvent): Boolean {
        pinch.onTouchEvent(event)
        // The events themselves are read once, in dispatchTouchEvent; this only keeps the stream
        // alive for the views above.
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
        clearHighlight()
        if (scroll.visibility == View.VISIBLE) {
            val row = verseRows.firstOrNull { it.surah == surah && it.ayah == ayah } ?: return
            row.block.setBackgroundColor(color)
            highlightRow = row.block
            return
        }
        val text = (content ?: body.text) as? android.text.Spannable ?: return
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
        highlightRow?.setBackgroundColor(android.graphics.Color.TRANSPARENT)
        highlightRow = null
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
        if (scroll.visibility == View.VISIBLE) {
            val row = verseRows.firstOrNull { it.surah == surah && it.ayah == ayah } ?: return
            if (heardRows.contains(row)) return
            row.block.setBackgroundColor(color)
            heardRows.add(row)
            return
        }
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
        for (row in heardRows) row.block.setBackgroundColor(android.graphics.Color.TRANSPARENT)
        heardRows.clear()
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

    /**
     * SPEC: free selection - the page's own text, selectable only while the reader asks for it.
     * The ayah's mark and number are part of the same run of characters, so a plain copy would
     * carry them; the copy made here leaves them behind.
     */
    private class SelectableText(
        context: Context,
        private val copyClean: (SelectableText) -> Boolean
    ) : TextView(context) {
        /** The text this view was given, kept so the view can be handed it back exactly. */
        var original: CharSequence? = null

        override fun onTextContextMenuItem(id: Int): Boolean {
            // The system's own Copy is what the reader reaches for once the handles are being
            // dragged, so it is answered here too and the mark never reaches the clipboard.
            if (id == android.R.id.copy && copyClean(this)) return true
            return super.onTextContextMenuItem(id)
        }
    }

    private fun dp(value: Float): Int = (value * resources.displayMetrics.density).toInt()

    private companion object {
        const val BASMALA = "بِسْمِ اللَّهِ الرَّحْمَٰنِ الرَّحِيمِ"
        const val LINE_MULTIPLIER = 1.12f
        /** The Arabic size of the verse column before the reader's own scale. */
        const val ARABIC_SP = 19f
        /** The translation never goes below this: under it, it stops being readable. */
        const val TRANSLATION_MIN_SP = 13f
        /** Nothing on the reader's page is set smaller than this. */
        const val MIN_SP = 11f
        /** The selection bar's own items: well clear of the platform's own menu ids. */
        const val ID_COPY = 0x0100
        const val ID_SHARE = 0x0101
        const val ID_DONE = 0x0102
    }
}
