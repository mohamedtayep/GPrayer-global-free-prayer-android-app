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
    var onAyahLongPress: ((surah: Int, ayah: Int, ruleId: String?) -> Unit)? = null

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
        breakStrategy = Layout.BREAK_STRATEGY_HIGH_QUALITY
        hyphenationFrequency = Layout.HYPHENATION_FREQUENCY_NONE
        letterSpacing = 0f
        if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.O) {
            // SPEC: the approved page is one continuous column, justified from edge to edge.
            justificationMode = Layout.JUSTIFICATION_MODE_INTER_WORD
        }
    }

    // SPEC: the sheet is fitted to the screen at 100%. A larger size is a bigger page than the
    // screen, so it scrolls - the one thing it must never do is cut its last line.
    private val pageScroll = ScrollView(context).apply {
        layoutParams = LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT)
        isFillViewport = false
    }

    /**
     * SPEC: the approved page's top band - the surah's name in the middle and the juz's name at
     * the page's own start, in the frame's gold, with the band's rule under them. It is a view of
     * its own and not a line of the text: it belongs to the page, so it is drawn on every page,
     * whether a surah starts there or not.
     */
    private class PageBand(context: Context) : View(context) {

        var surah: String = ""
        var juz: String = ""
        var gold: Int = 0
        var textSizePx: Float = 0f

        private val paint = Paint(Paint.ANTI_ALIAS_FLAG)
        private val rule = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE }

        override fun onDraw(canvas: Canvas) {
            val w = width.toFloat()
            val h = height.toFloat()
            if (w <= 0f || h <= 0f) return
            paint.color = gold
            paint.textAlign = Paint.Align.CENTER
            paint.typeface = Fonts.bold(context)
            paint.textSize = textSizePx
            val baseline = h * 0.62f
            if (surah.isNotEmpty()) canvas.drawText(surah, w / 2f, baseline, paint)
            paint.typeface = Fonts.regular(context)
            paint.textSize = textSizePx * 0.72f
            paint.textAlign = Paint.Align.RIGHT
            if (juz.isNotEmpty()) canvas.drawText(juz, w - textSizePx * 0.6f, baseline, paint)
            rule.color = gold
            rule.strokeWidth = (h * 0.05f).coerceAtLeast(1f)
            canvas.drawLine(h * 0.25f, h - rule.strokeWidth, w - h * 0.25f, h - rule.strokeWidth, rule)
        }
    }

    private val band = PageBand(context)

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

    internal var page = 0
        private set
    private var paletteNight = true
    private var ink = 0
    private var gold = 0
    private var paper = 0
    /** The page's number as the frame measures it: built once per page, never per frame. */
    private var numberLabel = ""
    /** How many lines the page actually sets: the printed count less any band line. */
    private var printedLines = 15

    /** Why the printed page was refused, for a test to say out loud. Empty when it is used. */
    var printedReject: String = ""

    /**
     * SPEC: which of the page's two surah names is drawn. true keeps the printed band from the
     * layout file (and leaves the sheet's own cartouche above it); false keeps the cartouche
     * alone. One line to switch, both paths kept.
     */
    private val SHOW_PRINTED_BAND = false

    /**
     * SPEC: the reader answered with a photograph of a printed Madinah page - one band at the top
     * inside the border, the text block under it, the number at the foot inside the border. Our
     * own cartouche above the band is not part of that page, so it is not drawn; the flag keeps
     * the path for a one-line reversal.
     */
    private val SHOW_CARTOUCHE = false
    private var content: SpannableStringBuilder? = null
    private var lastFitWidth = 0
    private var lastFitHeight = 0
    /** The size the page's fit last settled on, so a pinch re-applies it without a new search. */
    private var fittedSize = 0f
    /** The size the medallions were built for: a different one rebuilds the page's text. */
    private var medallionSize = -1f

    /** Whether the page's lines have already been stretched to the foot rule. */
    private var fillDone = false
    /** The text width the page was stretched to, and the layout it was built from. */
    private var builtWidth = -1
    private var builtGeneration = Int.MIN_VALUE
    /** One rebuild is queued at a time when the printed layout lands mid-draw. */
    private var rebuildPosted = false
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
        if (SHOW_CARTOUCHE) addView(band)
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

        fun key(context: Context, page: Int, night: Boolean, sizeSp: Float, width: Int): String = listOf(
            page,
            night,
            language,
            Prefs.tajweed,
            Prefs.quranFontFamily,
            Prefs.quranTextScale,
            Prefs.quranRiwaya,
            // The ayah's medallion is drawn at a diameter taken from the body's size, so a page
            // built at one size is not the same page at another.
            (sizeSp * 10f).toInt(),
            // The printed page's breaks come from the layout, and its lines are stretched to the
            // width it has: a page built before the layout landed, or at another width, is not
            // this page.
            com.gprayer.app.core.MushafLayout.generation,
            width
        ).joinToString("|")

        @Synchronized
        fun get(context: Context, page: Int, night: Boolean, sizeSp: Float, width: Int): android.text.SpannableStringBuilder? =
            entries[key(context, page, night, sizeSp, width)]

        @Synchronized
        fun put(context: Context, page: Int, night: Boolean, sizeSp: Float, width: Int, text: android.text.SpannableStringBuilder) {
            entries[key(context, page, night, sizeSp, width)] = text
            while (entries.size > MAX) {
                val oldest = entries.keys.firstOrNull() ?: break
                entries.remove(oldest)
            }
        }

        @Synchronized
        fun clear() = entries.clear()
    }

    /** A fresh, editable copy: spans are per view, the built text is shared. */
    /** The page's own text, built again at the size its medallions are drawn for. */
    private fun rebuild() {
        val built = pageText(context, page)
        content = built
        body.setText(built, TextView.BufferType.SPANNABLE)
        fillLines()
    }

    /**
     * SPEC: the block fills the inner area line for line. The count comes from the page that was
     * actually built, not from the printed page's fifteen, so a page that came out shorter still
     * ends on the foot rule instead of hanging in the middle of the sheet.
     */
    private fun fillLines() {
        val text = content ?: return
        val width = pageScroll.width - body.paddingLeft - body.paddingRight
        val height = pageScroll.height - body.paddingTop - body.paddingBottom
        if (width <= 0 || height <= 0 || fittedSize <= 0f) return
        val leading = leadingFor(fittedSize)
        val probe = TextPaint(body.paint)
        val natural = measure(text, probe, width, leading).height
        val lines = printedLines.coerceAtLeast(2)
        val slack = ((height - natural).coerceAtLeast(0)).toFloat() / (lines - 1).toFloat()
        body.setLineSpacing(leading + slack, 1f)
    }

    /** The size the page's own body is set at right now, for the medallions it draws. */
    private fun arabicBodySp(): Float = body.textSize / resources.displayMetrics.scaledDensity

    private fun pageText(context: Context, page: Int): android.text.SpannableStringBuilder {
        PageTextCache.sync(com.gprayer.app.core.LocaleHelper.tag())
        val size = arabicBodySp()
        val width = textBlockWidth()
        val cached = PageTextCache.get(context, page, paletteNight, size, width)
        if (cached != null) return android.text.SpannableStringBuilder(cached)
        val built = build(context, page)
        PageTextCache.put(context, page, paletteNight, size, width, android.text.SpannableStringBuilder(built))
        return built
    }

    fun setPage(context: Context, page: Int, palette: Palette) {
        // A page that is turned, or rebuilt, is not the page a selection was made on.
        if (isFreeSelecting) setFreeSelection(false)
        // The page reads the reader's size and font settings, so prefs must be up first.
        Prefs.init(context)
        // SPEC: the printed page's own lines are read once, off this frame. Until they land the
        // page flows, and it is built again the moment they do (see dispatchDraw).
        com.gprayer.app.core.MushafLayout.prefetch(context)
        this.page = page
        paletteNight = palette.night
        // SPEC (spec-page-styles): the page's own ink, day and night.
        ink = if (palette.night) 0xFFE8DFC8.toInt() else 0xFF1A1814.toInt()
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
        // SPEC: the approved page - the band at its head carries the surah and the juz, every page.
        if (SHOW_CARTOUCHE) {
            band.gold = gold
            band.textSizePx = 13f * resources.displayMetrics.scaledDensity
            band.surah = context.getString(R.string.surah_band, QuranMeta.name(QuranPages.surahOfPage(context, page)))
            band.juz = context.getString(
                R.string.juz_label,
                Digits.of(QuranPages.juzOfPage(context, page))
            )
            band.invalidate()
        }
        number.setTextColor(ink)
        number.typeface = Fonts.bold(context)
        number.textSize = 11f
        number.text = Digits.of(page)
        // SPEC: the frame draws every time the page does; the string it measures is kept, not
        // built again on every frame.
        numberLabel = Digits.of(page)
        fillDone = false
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
        // SPEC: the printed page's layout is read off this frame, so a page drawn before it landed
        // is built again as soon as it does - once, and never inside the draw itself.
        if (com.gprayer.app.core.MushafLayout.generation != builtGeneration && !rebuildPosted) {
            rebuildPosted = true
            post {
                rebuildPosted = false
                if (com.gprayer.app.core.MushafLayout.generation != builtGeneration) {
                    builtGeneration = com.gprayer.app.core.MushafLayout.generation
                    rebuild()
                }
            }
        }
        if (gold != 0 && width > 0 && height > 0 && computeSheet()) {
            // SPEC: the sheet is the paper; round it is the reader's own background.
            fillPaint.color = paper
            canvas.drawRoundRect(sheet, dp(6f).toFloat(), dp(6f).toFloat(), fillPaint)
            drawFrame(canvas)
            drawCorners(canvas)
            drawNumberTab(canvas)
        }
        super.dispatchDraw(canvas)
    }

    /**
     * SPEC: the approved page is a sheet of paper with the printed page's own proportions - not a
     * screen of text. Its height follows from its width (Madinah 14.5 x 20.5cm), it is centred in
     * what the reader's row leaves, and the space round it is background, not paper.
     */
    private val sheet = RectF()

    private fun computeSheet(): Boolean {
        val w = width
        val h = height
        if (w <= 0 || h <= 0) return false
        val top = statusInset() + dp(52f).toFloat()
        // SPEC: the sheet keeps the reader's ribbon clear - the page number sits at its foot and
        // the toolbar used to be drawn straight over it.
        val available = h - top - bottomInsetPx
        if (available <= dp(80f)) return false
        // SPEC: the printed page uses the height it is given. The width is what fits the screen,
        // and the fifteen lines stand in the sheet from the head rule to the foot rule: a sheet
        // that stopped two thirds of the way down was not a page of the mushaf.
        val sheetWidth = minOf(w - 2 * dp(8f), dp(MAX_SHEET_WIDTH_DP)).toFloat()
        val sheetHeight = available.toFloat()
        val left = (w - sheetWidth) / 2f
        val sheetTop = top
        sheet.set(left, sheetTop, left + sheetWidth, sheetTop + sheetHeight)
        return true
    }

    /** The frame's rule stands this far in from the sheet's sides and foot. */
    private fun frameInset(): Float = dp(MushafFrame.BAND_DP).toFloat()

    /** The head rule stands inside the sheet's head, so the reader's row never cuts it. */
    private fun frameTop(): Float = sheet.top + frameInset()

    /**
     * SPEC: the printed sheet's frame - a rule at the edge and a quieter one inside it, so the
     * page reads as a page and not as a screen. It is drawn before the children, so no verse is
     * ever covered, and every measurement comes from the view's own size.
     */
    private fun drawFrame(canvas: Canvas) {
        if (sheet.width() <= 0f || sheet.height() <= 0f) return
        MushafFrame.draw(
            canvas,
            context,
            sheet,
            paletteNight,
            paper,
            resources.displayMetrics.density
        )
    }

    /** The printed frame's own corners: one vector turned into each of the four. */
    private fun drawCorners(canvas: Canvas) {
        // The traced frame carries its own corners.
    }

    /** The page's number, set into a capsule that sits on the frame's foot rule. */
    private fun drawNumberTab(canvas: Canvas) {
        if (numberLabel.isEmpty()) return
        // SPEC: 38 x 17dp, paper inside, the page's number 11sp in the page's own red on the
        // frame's foot edge. The number is drawn here, with the medallion it belongs to, so it
        // can never be laid out somewhere else.
        val cx = sheet.centerX()
        val cy = sheet.bottom - dp(8.5f).toFloat()
        val half = dp(19f).toFloat()
        val h = dp(8.5f).toFloat()
        ruleRect.set(cx - half, cy - h, cx + half, cy + h)
        fillPaint.color = paper
        canvas.drawRoundRect(ruleRect, h, h, fillPaint)
        val edge = if (paletteNight) MushafFrame.NIGHT_TINT else 0xFFB03A2A.toInt()
        framePaint.color = edge
        framePaint.strokeWidth = dp(0.7f).toFloat().coerceAtLeast(1f)
        canvas.drawRoundRect(ruleRect, h, h, framePaint)
        val np = number.paint
        np.color = edge
        np.typeface = Fonts.bold(context)
        np.textAlign = Paint.Align.CENTER
        np.textSize = dp(11f).toFloat()
        val baseline = cy - (np.fontMetrics.ascent + np.fontMetrics.descent) / 2f
        canvas.drawText(numberLabel, cx, baseline, np)
    }

    /** The top of the system's bars, as the last inset pass reported it; -1 until one arrives. */
    private var lastTopInset = -1

    /**
     * How much of the bottom the reader's own controls cover: the sheet stops above them, so the
     * page number is never drawn under the ribbon.
     */
    var bottomInsetPx: Int = 0
        set(value) {
            if (field == value) return
            field = value
            lastFitWidth = 0
            lastFitHeight = 0
            applyPagePadding()
            requestLayout()
            invalidate()
        }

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

    /**
     * SPEC: the page's block fills the inner area line for line. The pitch cannot be set after
     * the text view has been laid out - a requestLayout raised inside onLayout does not run
     * again before the next draw - so the page's own line count is taken here, before the
     * measure that matters, and the spare height is shared over the lines the page really has.
     */
    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
        super.onMeasure(widthMeasureSpec, heightMeasureSpec)
        if (pageScroll.visibility == View.VISIBLE) return
        val text = content ?: return
        val width = pageScroll.width - body.paddingLeft - body.paddingRight
        val height = pageScroll.height - body.paddingTop - body.paddingBottom
        if (width <= 0 || height <= 0 || fittedSize <= 0f) return
        val scaled = resources.displayMetrics.scaledDensity
        val probe = TextPaint(body.paint).apply { textSize = fittedSize * scaled }
        val natural = measure(text, probe, width, leadingFor(fittedSize))
        val lines = natural.lineCount
        if (lines < 2) return
        val spare = height - natural.height
        val per = if (spare > 0) spare.toFloat() / (lines - 1).toFloat() else 0f
        if (kotlin.math.abs(body.lineSpacingExtra - per) > 0.4f) {
            body.setLineSpacing(leadingFor(fittedSize) + per, 1f)
            // Measure again with the pitch the page will be drawn at.
            super.onMeasure(widthMeasureSpec, heightMeasureSpec)
        }
    }

    override fun onLayout(changed: Boolean, left: Int, top: Int, right: Int, bottom: Int) {
        super.onLayout(changed, left, top, right, bottom)
        fit()
        spreadLines()
        // The line count is only known once the text has been laid out, so the spread is asked
        // for again on the next frame instead of being lost to the pass that had no layout yet.
        post {
            enforceFit()
            spreadLines()
        }
    }

    private var shrinking = false

    /**
     * SPEC: the page never runs over the frame. The measure is a promise, the layout is the fact:
     * when the text the page really set is taller than the box the sheet gives it, the size comes
     * down a step at a time until the last line stands inside the foot rule.
     */
    private fun enforceFit() {
        if (scroll.visibility == View.VISIBLE) return
        if (fittedSize <= 0f || shrinking) return
        val layout = body.layout ?: return
        val box = body.height - body.paddingTop - body.paddingBottom
        if (box <= 0 || layout.height <= box) return
        shrinking = true
        appliedGap = -1f
        lastFitWidth = 0
        lastFitHeight = 0
        applyFit((fittedSize * 0.96f).coerceAtLeast(8f))
        post { shrinking = false }
    }

    /** The line gap the page is set at now, so a spread is applied once and never in a loop. */
    private var appliedGap = -1f

    /**
     * SPEC: the page's lines stand on its whole inner height - the last line on the foot rule,
     * not floating in the middle of the sheet. The gap is measured from the layout the page
     * really set, because the verses flow into each other and the text's own newlines say nothing
     * about how many lines the sheet holds.
     */
    private fun spreadLines() {
        if (scroll.visibility == View.VISIBLE) return
        if (fittedSize <= 0f) return
        val lines = body.lineCount
        if (lines < 2) return
        val available = pageScroll.height - body.paddingTop - body.paddingBottom
        if (available <= 0) return
        val textHeight = body.height - body.paddingTop - body.paddingBottom
        if (textHeight <= 0) return
        val base = leadingFor(fittedSize * viewScale)
        val wanted = if (textHeight < available) {
            base + (available - textHeight).toFloat() / (lines - 1).toFloat()
        } else {
            base
        }
        if (kotlin.math.abs(wanted - appliedGap) < 0.5f) return
        appliedGap = wanted
        body.setLineSpacing(wanted, 1f)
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
    private fun pageSide(): Int =
        if (sheet.width() <= 0f) dp(20f)
        else (sheet.width() * (1f - TEXT_WIDTH_OF_SHEET) / 2f).toInt()

    /** The head of the sheet: the band stands in it, and no verse does. */
    private fun headHeight(): Int {
        // SPEC: the text never stands on the frame's own ornament. The printed band is drawn at
        // the sheet's edge, so the head is at least as deep as that band plus a line of air,
        // whatever fraction of the sheet the print's own head would be.
        val floor = dp(MushafFrame.BAND_DP) + dp(22f)
        val fraction = headFraction()
        return fraction.coerceAtLeast(floor)
    }

    private fun headFraction(): Int =
        if (!SHOW_CARTOUCHE) {
            // No cartouche: the printed band is the page's first line, so the head keeps only the
            // frame's own margin.
            if (sheet.height() <= 0f) dp(18f) else (sheet.height() * 0.03f).toInt().coerceAtLeast(dp(12f))
        } else if (sheet.height() <= 0f) dp(52f) else (sheet.height() * HEAD_OF_SHEET).toInt()

    /** The foot of the sheet: the page's number in its capsule, and nothing else. */
    private fun footHeight(): Int {
        // Same rule at the foot: the ornament is drawn there too, and the last line must stand
        // above it, not on it.
        val floor = dp(MushafFrame.BAND_DP).toInt()
        val fraction = if (sheet.height() <= 0f) dp(40f) else (sheet.height() * FOOT_OF_SHEET).toInt()
        return fraction.coerceAtLeast(floor)
    }

    /** The band's own height: the surah's name, the juz's name and the rule under them. */
    private fun bandHeight(): Int =
        if (sheet.height() <= 0f) dp(34f)
        else (headHeight() * 0.64f).toInt().coerceAtLeast(dp(22f))

    private fun pageTop(): Int = (sheet.top + headHeight()).toInt()

    private fun pageBottom(): Int = footHeight()

    private fun applyPagePadding() {
        if (width <= 0 || !computeSheet()) return
        // SPEC: the page keeps the printed sheet's own margins - a tenth of its width at each
        // side, a tenth of its height at the head and six hundredths at the foot. Every one of
        // them is a fraction of the sheet, never a fixed dp, so the printed rhythm survives every
        // screen size instead of holding on one and drifting on the rest.
        val side = pageSide()
        // The band sits inside the frame's head, from the frame to the frame.
        val inset = frameInset().toInt()
        val bandParams = if (SHOW_CARTOUCHE) band.layoutParams as? LayoutParams else null
        if (bandParams != null) {
            val bandTop = (sheet.top + headHeight() * 0.16f).toInt()
            if (bandParams.width != sheet.width().toInt() - 2 * inset ||
                bandParams.height != bandHeight() ||
                bandParams.topMargin != bandTop ||
                bandParams.leftMargin != sheet.left.toInt() + inset
            ) {
                bandParams.width = sheet.width().toInt() - 2 * inset
                bandParams.height = bandHeight()
                bandParams.topMargin = bandTop
                bandParams.leftMargin = sheet.left.toInt() + inset
                bandParams.rightMargin = (width - sheet.right).toInt() + inset
                band.layoutParams = bandParams
            }
        }
        val top = pageTop()
        val bottom = (height - sheet.bottom + pageBottom()).toInt()
        val right = (width - sheet.right).toInt() + side
        // SPEC: the text is laid into the sheet's own inner height, not into its natural one:
        // a box that hugs the text leaves the paper under the last line empty, which is what the
        // page looked like. With the box fixed, the leading distribution fills it.
        val inner = (sheet.height() - headHeight() - footHeight()).toInt().coerceAtLeast(1)
        // The view's height carries its own padding, so the box the text draws in is exactly the
        // sheet's inner height and nothing more.
        val boxHeight = inner + top + bottom
        val params = body.layoutParams
        if (params != null && params.height != boxHeight) {
            params.height = boxHeight
            body.layoutParams = params
            lastFitWidth = 0
            lastFitHeight = 0
        }
        if (body.paddingLeft == side && body.paddingTop == top && body.paddingBottom == bottom) return
        body.setPadding(side, top, right, bottom)
        column.setPadding(side, top, right, bottom)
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
        // SPEC: one size for the whole book - the size at which the widest line of the printed
        // mushaf fills the sheet's own text width. No per-page search, no stretching.
        val scaled = resources.displayMetrics.scaledDensity
        val bookSize = width / WIDEST_LINE_EM / scaled
        val paint = TextPaint(body.paint)
        // SPEC: the printed page's rhythm is taken from the sheet, so fifteen lines stand in the
        // sheet's own text height by construction - the page needs no floor and never scrolls.
        // The walk only guards the pages that wrap tighter than the print: it comes down from the
        // book's size until this page's own verses are no taller than the sheet.
        var low = 5f
        // SPEC (the user's decision, 20 Dec): the size is found from the page's own width and its
        // own words, so the page fills its sheet instead of hanging in the top third of it. The
        // book's size is the starting point, and a page with room left grows into it.
        var high = bookSize * 1.45f
        repeat(12) {
            val mid = (low + high) / 2f
            paint.textSize = mid * scaled
            if (measure(text, paint, width, leadingFor(mid)).height <= height) low = mid else high = mid
        }
        val best = low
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
        // SPEC: the sheet's size control and a pinch are one multiplier on the book's own size,
        // the same on every page. There is no floor here: the page is always complete, and the
        // multiplier is what the reader asked for.
        val size = best * viewScale
        // SPEC: the rhythm is the printed page's own - a pitch of 2.86 em, taken from the sheet -
        // so it is the same on every page and every screen, and it is never stretched. Growing
        // the size grows the sheet's text with it, so the page keeps its proportions.
        paint.textSize = size * scaled
        val leading = leadingFor(size)
        body.setTextSize(TypedValue.COMPLEX_UNIT_SP, size)
        // SPEC: the sheet's height is filled line for line. The size comes from the width, as
        // before; whatever height is left over is shared out between the page's own line gaps, so
        // the last line stands on the foot rule instead of hanging in the middle of the sheet.
        // The lines this page really sets, measured here instead of counted from the text: the
        // verses flow into each other, so the page's own breaks are the only count that is true.
        val probe = TextPaint(body.paint).apply { textSize = size * scaled }
        val layout = measure(text, probe, width, leading)
        val natural = layout.height
        val lines = layout.lineCount.coerceAtLeast(2)
        val slack = ((height - natural).coerceAtLeast(0)).toFloat() / (lines - 1).toFloat()
        body.setLineSpacing(leading + slack, 1f)
        // The medallions are drawn by their spans, so a change of size has to rebuild the page.
        // The printed page's stretch is measured at the page's own width, and its breaks come from
        // the layout, so a new width or an arriving layout rebuilds it too.
        if (kotlin.math.abs(size - medallionSize) > 0.05f || width != builtWidth ||
            com.gprayer.app.core.MushafLayout.generation != builtGeneration
        ) {
            medallionSize = size
            builtWidth = width
            builtGeneration = com.gprayer.app.core.MushafLayout.generation
            rebuild()
        }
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
        // The approved page draws the ayah's number inside a medallion instead of the mark, so
        // its range is ornament too and never reaches the clipboard.
        for (span in text.getSpans(0, text.length, MedallionSpan::class.java)) {
            val start = text.getSpanStart(span)
            val end = text.getSpanEnd(span)
            if (start in 0 until end) out.add(start until end)
        }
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
            // SPEC: the translation-only page carries no Arabic at all - not the verses, not the
            // basmala. The surah's own name stays, because it is the page's own label.
            val showArabic =
                com.gprayer.app.core.TranslationMode.of(context) != com.gprayer.app.core.TranslationMode.TRANSLATION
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
                    if (s != 9 && showArabic) {
                        val basmalaView = basmalaRow(context)
                        // In al-Fatiha the basmala is verse one, so it is a verse block like any
                        // other: its translation sits under it and a tap opens that verse.
                        if (s == 1) {
                            val (block, translation) = verseBlock(context, 1, 1, BASMALA, info, basmalaView, showArabic)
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
                    val (block, translation) = verseBlock(context, s, n, arabic, info, arabicView, showArabic)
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
        arabicView: TextView,
        showArabic: Boolean
    ): Pair<LinearLayout, TextView?> {
        var translationView: TextView? = null
        val block = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            layoutParams = fill()
            setPadding(dp(2f), dp(10f), dp(2f), dp(10f))
            isClickable = true
            isFocusable = true
            setOnClickListener { onAyahClick?.invoke(surah, ayah) }
            // A long click carries no coordinates, so the press point is kept from the touch.
            var pressX = 0f
            var pressY = 0f
            setOnTouchListener { _, event ->
                if (event.actionMasked == MotionEvent.ACTION_DOWN) {
                    pressX = event.x
                    pressY = event.y
                }
                false
            }
            setOnLongClickListener {
                // A page with no Arabic has no tajweed to name, so the press maps to what is there.
                val target = if (showArabic) arabicView else translationView ?: arabicView
                onAyahLongPress?.invoke(
                    surah,
                    ayah,
                    ruleAt(target, pressX - target.left, pressY - target.top)
                )
                true
            }
        }
        if (showArabic) block.addView(arabicView)
        val words = com.gprayer.app.core.TranslationRepository.forDisplay(
            com.gprayer.app.core.TranslationRepository.ayah(context, surah, ayah)
        )
        if (words.isNotBlank() && words != arabic) {
            val rtl = info?.isRtl == true
            val view = SelectableText(context) { copySelection(it) }.apply {
                text = words
                setTextSize(TypedValue.COMPLEX_UNIT_SP, translationSp())
                setTextColor((ink and 0x00FFFFFF) or 0xCC000000.toInt())
                textDirection = if (rtl) View.TEXT_DIRECTION_RTL else View.TEXT_DIRECTION_LTR
                gravity = if (rtl) Gravity.END else Gravity.START
                setPadding(dp(4f), dp(7f), dp(4f), 0)
                setLineSpacing(dp(3f).toFloat(), 1.30f)
                layoutParams = fill()
            }
            Fonts.body(view, context)
            block.addView(view)
            translationView = view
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

    /**
     * SPEC: the printed page's pitch - the sheet's text height over its fifteen lines, which is
     * 2.86 times the em - expressed as the spacing a line adds to its own height. It is the same
     * ratio on every page and every screen, and it is never stretched: only the size grows.
     */
    private fun leadingFor(sizeSp: Float): Float {
        val scaled = resources.displayMetrics.scaledDensity
        val target = PITCH_OF_EM * sizeSp * scaled
        val fm = body.paint.fontMetrics
        return (target - (fm.descent - fm.ascent)).coerceAtLeast(0f)
    }

    private fun measure(text: CharSequence, paint: TextPaint, width: Int, extra: Float): StaticLayout =
        StaticLayout.Builder.obtain(text, 0, text.length, paint, width)
            .setLineSpacing(extra, 1f)
            .setAlignment(Layout.Alignment.ALIGN_CENTER)
            // The measure has to be the layout the page really draws: justified, high quality
            // breaking, centred. A measure that breaks differently reports a shorter page than
            // the one that appears, and the text runs over the foot ornament.
            .setBreakStrategy(Layout.BREAK_STRATEGY_HIGH_QUALITY)
            .setHyphenationFrequency(Layout.HYPHENATION_FREQUENCY_NONE)
            .setJustificationMode(Layout.JUSTIFICATION_MODE_INTER_WORD)
            .setIncludePad(true)
            .build()

    /**
     * The page as text: the printed page's own lines when the layout is there, and the verses of
     * the page in flow when it is not.
     */
    /** True when this page was set from the printed layout, false when it fell back to flowing. */
    internal var printedPath = false
        private set

    internal fun build(context: Context, page: Int): SpannableStringBuilder {
        buildPrinted(context, page)?.let { printedPath = true; return it }
        printedPath = false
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
                    appendBasmala(out, context, s)
                    if (s == 1 && from < 2) from = 2
                    out.append("\n")
                }
            }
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
                out.append("\u2060")
                val markStart = out.length
                out.append(Digits.of(n))
                // SPEC: the approved medallion - the number in a rosette seven tenths of the
                // line's height, drawn inside the line it ends.
                out.setSpan(
                    MedallionSpan(
                        resources.displayMetrics.density,
                        gold,
                        ink,
                        MEDALLION_OF_EM * arabicBodySp() *
                            resources.displayMetrics.scaledDensity,
                        Digits.of(n),
                        paper,
                        if (paletteNight) MushafFrame.NIGHT_TINT else 0xFFB03A2A.toInt()
                    ),
                    markStart, out.length, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE
                )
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
            // SPEC: the page is one continuous column. A verse does not end its line - the text
            // flows on to the page's width and the lines are justified edge to edge, the way the
            // printed page sets them. Only a band or a basmala takes a line of its own.
        }
        return out
    }

    /**
     * SPEC: a tajweed colour that remembers the rule behind it. The colour is what the reader
     * sees; the id is what the verse's menu names and explains, and it costs nothing per span.
     */
    class TajweedSpan(val ruleId: String, color: Int) : ForegroundColorSpan(color)

    /**
     * The tajweed rule under a point of one of the page's text views, or null when the page is
     * not coloured there. The slice named is the same focus range that is drawn.
     */
    private fun ruleAt(target: TextView, x: Float, y: Float): String? {
        if (!Prefs.tajweed) return null
        val layout = target.layout ?: return null
        if (layout.lineCount == 0) return null
        val localX = x - target.compoundPaddingLeft
        val localY = y - target.extendedPaddingTop
        if (localY < 0f || localY > layout.height) return null
        val text = target.text as? Spanned ?: return null
        if (text.isEmpty()) return null
        val line = layout.getLineForVertical(localY.toInt())
        val offset = layout.getOffsetForHorizontal(line, localX)
            .coerceIn(0, text.length - 1)
        return text.getSpans(offset, offset + 1, TajweedSpan::class.java).firstOrNull()?.ruleId
    }

    /**
     * SPEC: the basmala as its own line of the page - gold, a little smaller than the body, and
     * centred, the way the printed page sets it above the surah it opens.
     */
    private fun appendBasmala(out: SpannableStringBuilder, context: Context, surah: Int) {
        if (surah == 9) return
        val start = out.length
        out.append(BASMALA)
        out.setSpan(ForegroundColorSpan(gold), start, out.length, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
        out.setSpan(RelativeSizeSpan(0.86f), start, out.length, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
        out.setSpan(
            AlignmentSpan.Standard(Layout.Alignment.ALIGN_CENTER),
            start, out.length, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE
        )
        // SPEC: in al-Fatiha the basmala is verse one. Drawing it here — styled like every other
        // surah's, and carrying the verse's own span — keeps the display consistent, the numbering
        // at 7 and the verse still tappable, with no copy of it left in the text below.
        if (surah == 1) {
            out.setSpan(
                VerseSpan(1, 1, ink, { s, a -> onAyahClick?.invoke(s, a) }),
                start, out.length, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE
            )
        }
    }

    /**
     * SPEC: the printed page - the layout's own lines in the layout's own order, broken where the
     * printed page breaks them. A line never re-wraps: its words come from the layout file, and the
     * only thing that grows to fill the sheet is the space between them. Null when this build has
     * no layout, so the flowing page stands in until it arrives.
     */
    private fun buildPrinted(context: Context, page: Int): SpannableStringBuilder? {
        val printed = com.gprayer.app.core.MushafLayout.await(context) ?: return null
        if (!printed.has(page)) return null
        val lines = printed.lineCount(page)
        if (lines <= 0) return null
        val verseCache = HashMap<Long, PrintedVerse>(8)
        if (!fitsPrintedText(context, printed, page, lines, verseCache)) return null
        val out = SpannableStringBuilder()
        val scaled = resources.displayMetrics.scaledDensity
        val size = arabicBodySp()
        val paint = TextPaint(body.paint).apply { textSize = (size * scaled).coerceAtLeast(1f) }
        val textWidth = textBlockWidth()
        val space = if (textWidth > 0) paint.measureText(" ").coerceAtLeast(0.1f) else 0f
        for (i in 0 until lines) {
            when (printed.kind(page, i)) {
                com.gprayer.app.core.MushafLayout.KIND_BAND -> {
                    // SPEC: the page names the surah twice - our cartouche in the sheet's head and
                    // the printed band a line under it. Which one stays is the reader's call and
                    // is still open, so both paths are kept and one flag switches between them.
                    if (SHOW_PRINTED_BAND) {
                        val s = printed.surahOfLine(page, i)
                        if (s in 1..114) band(out, context, s)
                    } else {
                        out.append("")
                        continue
                    }
                }
                com.gprayer.app.core.MushafLayout.KIND_BASMALA -> {
                    val s = printed.surahOfLine(page, i)
                    if (s in 1..114) appendBasmala(out, context, s)
                }
                else -> appendPrintedLine(
                    context, printed, page, i, printed.isCentered(page, i),
                    out, paint, space, textWidth, verseCache
                )
            }
            // One line, one paragraph: the break stands where the printed page puts it.
            if (i < lines - 1) out.append("\n")
        }
        // The lines that were actually set: the band is gone, so the stretch is shared over what
        // is on the page, not over the printed count.
        printedLines = out.count { it == '\n' } + 1
        return out
    }

    /**
     * A page whose text and whose layout disagree on a word count is not built from the layout:
     * the flowing page stands in rather than a page that has lost a word.
     */
    private fun fitsPrintedText(
        context: Context,
        printed: com.gprayer.app.core.MushafLayout,
        page: Int,
        lines: Int,
        cache: HashMap<Long, PrintedVerse>
    ): Boolean {
        for (i in 0 until lines) {
            if (printed.kind(page, i) != com.gprayer.app.core.MushafLayout.KIND_TEXT) continue
            val count = printed.wordCount(page, i)
            for (k in 0 until count) {
                val word = printed.word(page, i, k)
                val verse = printedVerse(
                    context,
                    cache,
                    com.gprayer.app.core.MushafLayout.surahOf(word),
                    com.gprayer.app.core.MushafLayout.ayahOf(word),
                    printed.verseWordCount(
                        com.gprayer.app.core.MushafLayout.surahOf(word),
                        com.gprayer.app.core.MushafLayout.ayahOf(word)
                    )
                ) ?: run {
                    printedReject = "no verse for ${com.gprayer.app.core.MushafLayout.surahOf(word)}:${com.gprayer.app.core.MushafLayout.ayahOf(word)}"
                    return false
                }
                val index = com.gprayer.app.core.MushafLayout.indexOf(word)
                if (index < 1 || index > verse.words.size) {
                    printedReject = "word index $index out of ${verse.words.size} in ${com.gprayer.app.core.MushafLayout.surahOf(word)}:${com.gprayer.app.core.MushafLayout.ayahOf(word)}"
                    return false
                }
                // SPEC: the printed page's count is the one the marks are mapped by. The two
                // verses the layout keeps whole are joined before this, so a count that still
                // differs is a page the flowing text draws better than a page drawn wrong.
                val expected = printed.verseWordCount(
                    com.gprayer.app.core.MushafLayout.surahOf(word),
                    com.gprayer.app.core.MushafLayout.ayahOf(word)
                )
                if (expected > 0 && verse.words.size != expected) {
                    printedReject = "count ${verse.words.size} != printed $expected in " +
                        "${com.gprayer.app.core.MushafLayout.surahOf(word)}:${com.gprayer.app.core.MushafLayout.ayahOf(word)}"
                    return false
                }
            }
        }
        return true
    }

    /**
     * One verse's text, its words, and where each word starts in it: split once per page. A word
     * the printed page keeps whole is one entry here with two runs in [merged] - its two halves in
     * the verse's own coordinates - so each half keeps its own colour.
     */
    private class PrintedVerse(
        val text: String,
        val words: List<String>,
        val offsets: IntArray,
        val merged: List<IntArray?>
    )

    private fun printedVerse(
        context: Context,
        cache: HashMap<Long, PrintedVerse>,
        surah: Int,
        ayah: Int,
        expected: Int
    ): PrintedVerse? {
        val key = (surah.toLong() shl 32) or (ayah.toLong() and 0xffffffffL)
        cache[key]?.let { return it }
        val verses = try {
            QuranDisplay.surah(context, surah)
        } catch (e: Exception) {
            return null
        }
        if (ayah < 1 || ayah > verses.size) return null
        val text = QuranDisplay.stripBasmala(context, surah, ayah, verses[ayah - 1])
        val words = ArrayList<String>(16)
        val offsets = ArrayList<Int>(16)
        var i = 0
        while (i < text.length) {
            while (i < text.length && text[i].isWhitespace()) i++
            val start = i
            while (i < text.length && !text[i].isWhitespace()) i++
            if (i > start) {
                words.add(text.substring(start, i))
                offsets.add(start)
            }
        }
        if (words.isEmpty()) return null
        val merged = ArrayList<IntArray?>(words.size)
        for (i in words.indices) merged.add(null)
        // SPEC: the app's text splits a word the printed page keeps whole. The pair is joined
        // here, before any word is mapped, so the word after it keeps its own mark.
        if (expected > 0 && words.size == expected + 1) {
            val whole = com.gprayer.app.core.MushafLayout.joinedWord(surah, ayah)
            if (whole != null) {
                for (i in 0 until words.size - 1) {
                    if (bareWord(words[i] + words[i + 1]) != whole) continue
                    merged[i] = intArrayOf(offsets[i], words[i].length, offsets[i + 1], words[i + 1].length)
                    words[i] = words[i] + words[i + 1]
                    words.removeAt(i + 1)
                    offsets.removeAt(i + 1)
                    merged.removeAt(i + 1)
                    break
                }
            }
        }
        val verse = PrintedVerse(text, words, offsets.toIntArray(), merged)
        cache[key] = verse
        return verse
    }

    /** One line of the printed page: its words, its marks, and the space between them. */
    private fun appendPrintedLine(
        context: Context,
        printed: com.gprayer.app.core.MushafLayout,
        page: Int,
        line: Int,
        centered: Boolean,
        out: SpannableStringBuilder,
        paint: TextPaint,
        space: Float,
        textWidth: Int,
        cache: HashMap<Long, PrintedVerse>
    ) {
        val count = printed.wordCount(page, line)
        if (count <= 0) return
        val scaled = resources.displayMetrics.scaledDensity
        val size = arabicBodySp()
        val lineStart = out.length
        var gaps = 0
        var verseSurah = -1
        var verseAyah = -1
        var verseStart = -1
        val ranges = ArrayList<IntArray>(3)
        for (k in 0 until count) {
            val word = printed.word(page, line, k)
            val s = com.gprayer.app.core.MushafLayout.surahOf(word)
            val a = com.gprayer.app.core.MushafLayout.ayahOf(word)
            val index = com.gprayer.app.core.MushafLayout.indexOf(word)
            val verse = printedVerse(context, cache, s, a, printed.verseWordCount(s, a)) ?: continue
            if (index < 1 || index > verse.words.size) continue
            if (s != verseSurah || a != verseAyah) {
                if (verseStart >= 0) ranges.add(intArrayOf(verseSurah, verseAyah, verseStart, out.length))
                verseSurah = s
                verseAyah = a
                if (out.length > lineStart) {
                    out.append(' ')
                    gaps++
                }
                verseStart = out.length
            } else {
                out.append(' ')
                gaps++
            }
            val text = verse.words[index - 1]
            val pageStart = out.length
            out.append(text)
            if (Prefs.tajweed) {
                val runs = verse.merged[index - 1]
                if (runs != null) {
                    colorTajweedPart(context, out, s, a, verse.text, runs[0], runs[0] + runs[1], pageStart)
                    colorTajweedPart(
                        context, out, s, a, verse.text,
                        runs[2], runs[2] + runs[3], pageStart + runs[1]
                    )
                } else {
                    val from = verse.offsets[index - 1]
                    colorTajweedPart(context, out, s, a, verse.text, from, from + text.length, pageStart)
                }
            }
            if (com.gprayer.app.core.MushafLayout.endsAyah(word)) {
                // The mark belongs to the verse's last word: the word joiner keeps a line from
                // ever starting with it.
                out.append("\u2060")
                val markStart = out.length
                out.append(Digits.of(a))
                out.setSpan(
                    MedallionSpan(
                        resources.displayMetrics.density,
                        gold,
                        ink,
                        MEDALLION_OF_EM * size * scaled,
                        Digits.of(a),
                        paper,
                        if (paletteNight) MushafFrame.NIGHT_TINT else 0xFFB03A2A.toInt()
                    ),
                    markStart, out.length, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE
                )
                if (TafsirPack.hasAsbab(context, s, a)) {
                    val diamondStart = out.length
                    out.append("\u2009")
                    out.setSpan(
                        DiamondSpan(resources.displayMetrics.density, gold),
                        diamondStart, out.length, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE
                    )
                }
            }
        }
        if (verseStart >= 0) ranges.add(intArrayOf(verseSurah, verseAyah, verseStart, out.length))
        for (r in ranges) {
            out.setSpan(
                VerseSpan(r[0], r[1], ink, { vs, va -> onAyahClick?.invoke(vs, va) }),
                r[2], r[3], Spanned.SPAN_EXCLUSIVE_EXCLUSIVE
            )
        }
        if (centered) {
            // SPEC: a line the printed page centres - the Fatiha's short verses, a surah's last
            // line - is centred as it stands and is never stretched.
            out.setSpan(
                AlignmentSpan.Standard(Layout.Alignment.ALIGN_CENTER),
                lineStart, out.length, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE
            )
            return
        }
        stretchLine(out, lineStart, out.length, gaps, paint, space, textWidth)
    }

    /**
     * SPEC: the printed line fills the sheet's width, and only the space between its words grows.
     * The words keep their own size and their own places in the line, so the break stands where the
     * layout file put it. A line the print left short - the last line of a surah - is left short.
     */
    private fun stretchLine(
        out: SpannableStringBuilder,
        start: Int,
        end: Int,
        gaps: Int,
        paint: TextPaint,
        space: Float,
        textWidth: Int
    ) {
        if (gaps <= 0 || textWidth <= 0 || space <= 0f || end <= start) return
        val natural = measuredWidth(out, start, end, paint)
        if (natural <= 0f || natural > textWidth) return
        // A short line is the print's own short line; stretching it would be a gap, not a line.
        if (natural < textWidth * 0.45f) return
        val scale = ((textWidth - natural) / gaps + space) / space
        if (scale <= 1.02f) return
        val capped = scale.coerceAtMost(9f)
        for (k in start until end) {
            if (out[k] == ' ') {
                out.setSpan(
                    android.text.style.ScaleXSpan(capped),
                    k, k + 1, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE
                )
            }
        }
    }

    /** The width one line of the page takes when nothing is stretched. */
    private fun measuredWidth(text: CharSequence, start: Int, end: Int, paint: TextPaint): Float {
        if (end <= start) return 0f
        return try {
            val layout = StaticLayout.Builder.obtain(text, start, end, paint, 1000000)
                .setIncludePad(false)
                .build()
            layout.getLineWidth(0)
        } catch (e: Exception) {
            0f
        }
    }

    /** A word with its marks taken off, so two spellings of the same word compare equal. */
    private fun bareWord(text: String): String {
        val out = StringBuilder(text.length)
        for (c in text) {
            when (Character.getType(c)) {
                Character.NON_SPACING_MARK.toInt(),
                Character.COMBINING_SPACING_MARK.toInt(),
                Character.ENCLOSING_MARK.toInt() -> Unit
                else -> out.append(c)
            }
        }
        return out.toString()
    }

    /** The width the page's text block has right now, in px; 0 before the first measure. */
    private fun textBlockWidth(): Int {
        val fromView = pageScroll.width - body.paddingLeft - body.paddingRight
        if (fromView > 0) return fromView
        if (sheet.width() > 0f) return (sheet.width() * TEXT_WIDTH_OF_SHEET).toInt()
        return 0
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
    ) = colorTajweedPart(context, out, surah, ayah, text, 0, text.length, verseStart)

    /**
     * Colours the annotated ranges of one verse, clipped to the part of it that stands on this
     * line: a printed line can hold the middle of a verse, and the colours follow its words.
     */
    private fun colorTajweedPart(
        context: Context,
        out: SpannableStringBuilder,
        surah: Int,
        ayah: Int,
        text: String,
        partStart: Int,
        partEnd: Int,
        pageStart: Int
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
            val a = charOf[from].coerceAtLeast(partStart)
            val b = charOf[to].coerceAtMost(partEnd)
            if (b <= a) continue
            out.setSpan(
                TajweedSpan(span.ruleId, color),
                pageStart + (a - partStart),
                pageStart + (b - partStart),
                Spanned.SPAN_EXCLUSIVE_EXCLUSIVE
            )
        }
    }

    private fun band(out: SpannableStringBuilder, context: Context, surah: Int) {
        val start = out.length
        // SPEC: the in-text band is not drawn any more - the frame carries the page's one title -
        // but the line stays whole for the flowing path, which still uses it.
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

    /**
     * SPEC: the approved medallion - the ayah's number inside a gold rosette whose diameter is
     * seven tenths of the line's height, so it always sits inside its own line and never pushes
     * the leading apart. The number is drawn by the span itself, so the text it replaces stays
     * clean for a copy and the tajweed colours on the verse around it are untouched.
     */
    private class MedallionSpan(
        private val density: Float,
        private val gold: Int,
        private val ink: Int,
        private val diameterPx: Float,
        private val digits: String,
        private val paperColour: Int,
        private val ringColour: Int
    ) : ReplacementSpan() {

        private val ring = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE }
        private val fill = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL }
        private val number = Paint(Paint.ANTI_ALIAS_FLAG)
        private val oval = RectF()

        override fun getSize(
            paint: Paint,
            text: CharSequence,
            start: Int,
            end: Int,
            fm: Paint.FontMetricsInt?
        ): Int {
            // The line is told to make room for the medallion, so a rosette larger than the
            // font's own box is never clipped by the line above it.
            if (fm != null) {
                val half = (diameterPx / 2f).toInt() + 1
                if (fm.ascent > -half) fm.ascent = -half
                if (fm.descent < half) fm.descent = half
                if (fm.top > -half) fm.top = -half
                if (fm.bottom < half) fm.bottom = half
            }
            return (diameterPx + density * 1.2f).toInt()
        }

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
            val d = diameterPx
            val cx = x + d / 2f + density * 0.6f
            val cy = (top + bottom) / 2f
            // SPEC: the printed page's mark - an oval, the paper inside it, the ink line round
            // it, and the number small and red in the middle of it.
            val halfW = d * 0.5f
            val halfH = d * 0.66f
            oval.set(cx - halfW, cy - halfH, cx + halfW, cy + halfH)
            fill.color = paperColour
            canvas.drawOval(oval, fill)
            ring.color = ringColour
            ring.strokeWidth = density * 0.45f
            canvas.drawOval(oval, ring)
            number.color = ringColour
            number.typeface = paint.typeface
            number.textAlign = Paint.Align.CENTER
            number.textSize = density * 6f
            // The number sits on the mark's centre by its own ink, not by the font's box.
            val fm = number.fontMetrics
            val inkCentre = (fm.ascent + fm.descent) / 2f
            canvas.drawText(digits, cx, cy - inkCentre, number)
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
                // The point is already resolved to a verse; the same point names the rule it
                // landed on, so the verse's menu can explain it without a second gesture.
                onAyahLongPress?.invoke(
                    span.surah,
                    span.ayah,
                    ruleAt(body, e.x - body.left, e.y - body.top)
                )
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
        /** SPEC: the printed Madinah sheet - its height is its width times this. */
        const val SHEET_RATIO = 1.414f
        /**
         * SPEC: the widest line of the printed mushaf in em of the reader's own font, measured on
         * all 8,820 text lines of the 604 pages (page 591 line 5). The one book size is the size
         * at which that line still fits the sheet's text width.
         */
        const val WIDEST_LINE_EM = 28.62f
        /**
         * SPEC: the printed sheet's own text block, as fractions of the sheet - the block runs
         * 11.5 of the Madinah sheet's 14.5cm, its head takes a tenth of the height and its foot
         * six hundredths. These are what make the page fill, and they are the reason a leading
         * of 1.75 never could: the printed pitch is 2.86 em, not 1.75.
         */
        const val TEXT_WIDTH_OF_SHEET = 0.613f
        const val HEAD_OF_SHEET = 0.10f
        const val FOOT_OF_SHEET = 0.06f
        /** The printed sheet's fifteen lines, the whole of its text block. */
        const val LINES_PER_SHEET = 15
        /**
         * SPEC: the printed page's rhythm, derived and not chosen - the text block's height over
         * its fifteen lines, divided by the em the widest line sets. It comes out at 2.86, the
         * reference page's 54px pitch over its 18.9px em, and it is the same on every screen
         * because every number it is made of is a fraction of the sheet.
         */
        val PITCH_OF_EM = (1f - HEAD_OF_SHEET - FOOT_OF_SHEET) * SHEET_RATIO * WIDEST_LINE_EM /
            (LINES_PER_SHEET * TEXT_WIDTH_OF_SHEET)
        /**
         * SPEC: the ayah's medallion, in em of the body - the approved 0.7 of a 1.75 line. It is
         * held in em of the letters and not of the new pitch, so the taller printed rhythm does
         * not swell the rosette into the lines above and below it.
         */
        const val MEDALLION_OF_EM = 1.22f
        /**
         * The widest sheet, in dp: the printed page's 440dp column over its 0.793 share of the
         * sheet. Past it the sheet stops growing, so a tablet reads the same page, larger.
         */
        const val MAX_SHEET_WIDTH_DP = 555f
    }
}
