package com.gprayer.app.ui

import android.content.Intent
import android.content.res.Configuration
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.text.Layout
import android.text.SpannableStringBuilder
import android.text.Spanned
import android.text.StaticLayout
import android.text.TextPaint
import android.text.style.BackgroundColorSpan
import android.util.TypedValue
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import android.widget.FrameLayout
import android.widget.ImageButton
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast
import androidx.recyclerview.widget.RecyclerView
import androidx.viewpager2.widget.ViewPager2
import com.gprayer.app.R
import com.gprayer.app.core.Digits
import com.gprayer.app.core.Fonts
import com.gprayer.app.core.Palette
import com.gprayer.app.core.Prefs
import com.gprayer.app.core.QuranDisplay
import com.gprayer.app.core.QuranMeta
import com.gprayer.app.core.QuranPages
import com.gprayer.app.core.QuranRepository
import com.gprayer.app.core.ReadingHistory

/**
 * The mushaf: printed pages turned by a horizontal drag, with a thin top strip and a
 * bottom action bar that stay out of the way until they are asked for.
 */
class QuranReaderActivity : BaseActivity() {

    companion object {
        const val EXTRA_SURAH = "surah"
        const val EXTRA_AYAH = "ayah"
        const val EXTRA_PAGE = "page"

        /** Opened as the app's home screen: the pill carries navigation. */
        const val EXTRA_HOME = "reader_home"
    }

    private lateinit var palette: Palette
    private lateinit var pager: ViewPager2
    private lateinit var readingScroll: android.widget.ScrollView
    private lateinit var readingText: TextView
    private lateinit var status: TextView

    private var pageMode = false
    private var twoPage = false
    private var currentPage = 1
    private var surah = 1
    private var ayahs: List<String> = emptyList()
    private var textSizeSp = 22f
    private var currentAyah = 1
    /** The verse the bottom bar acts on: the last one tapped, or the page's first verse. */
    private var verseSurah = 1
    private var verseAyah = 1
    private var highlightAyah = 0
    private var lastRecorded = 0L
    private var chromeVisible = false
    private var zoomed = false
    private val handler = Handler(Looper.getMainLooper())
    private val hideChrome = Runnable { setChrome(false) }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_quran_reader)
        palette = Palette.of(this)
        applyPaletteToStatusBar()

        surah = intent.getIntExtra(EXTRA_SURAH, 1).coerceIn(1, QuranMeta.SURAH_COUNT)
        val startAyah = intent.getIntExtra(EXTRA_AYAH, 1).coerceIn(1, QuranMeta.ayahCounts[surah - 1])
        val startPage = intent.getIntExtra(EXTRA_PAGE, 0)
        highlightAyah = if (startPage > 0 && intent.hasExtra(EXTRA_AYAH)) startAyah else 0
        // Printed-page proportion: the script is 5.6% of the page width by default, so the
        // ratio holds on every screen instead of growing on a big phone.
        val pageWidthDp = resources.configuration.screenWidthDp.toFloat()
        textSizeSp = Prefs.quranFontSize.takeIf { it > 0f } ?: (pageWidthDp * 0.056f)

        ayahs = QuranDisplay.surah(this, surah)
        verseSurah = surah
        verseAyah = startAyah
        currentAyah = startAyah

        status = findViewById(R.id.readerStatus)
        Fonts.body(status, this, true)

        readingText = findViewById(R.id.readingText)
        readingScroll = findViewById(R.id.readingScroll)
        readingText.setTextColor(palette.text)
        readingText.typeface = Fonts.script(this)
        if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.O) {
            readingText.justificationMode = Layout.JUSTIFICATION_MODE_INTER_WORD
        }
        // Break only at word boundaries: Arabic words must never be split across lines.
        readingText.breakStrategy = Layout.BREAK_STRATEGY_SIMPLE
        readingText.hyphenationFrequency = Layout.HYPHENATION_FREQUENCY_NONE

        pager = findViewById(R.id.pagePager)
        pager.offscreenPageLimit = 1
        pager.registerOnPageChangeCallback(object : ViewPager2.OnPageChangeCallback() {
            override fun onPageSelected(position: Int) {
                val page = pageOfPosition(position)
                if (page == currentPage && pageMode) return
                currentPage = page
                Prefs.quranLastPage = page
                val first = firstVerseOf(page)
                if (first != null) {
                    verseSurah = first.first
                    verseAyah = first.second
                    currentAyah = first.second
                }
                updateStatus()
                recordReading()
            }
        })

        wireChrome()
        wirePillNav(intent.getBooleanExtra(EXTRA_HOME, false))

        pageMode = Prefs.quranPageMode && QuranPages.available(this)
        currentPage = Prefs.quranLastPage.coerceIn(1, QuranPages.PAGE_COUNT)
        if (startPage > 0) {
            pageMode = true
            currentPage = startPage.coerceIn(1, QuranPages.PAGE_COUNT)
        } else if (pageMode) {
            currentPage = QuranPages.pageOf(this, surah, startAyah)
        }
        if (pageMode) showPager(false) else showContinuous()
        setChrome(false)
        offerContinue(intent.hasExtra(EXTRA_PAGE) || intent.hasExtra(EXTRA_AYAH))
        recordReading()
    }

    /** The two strips: the index and where you are on top, the verse actions below. */
    private fun wireChrome() {
        findViewById<ImageButton>(R.id.btnMenu).apply {
            setColorFilter(palette.gold)
            setOnClickListener {
                startActivity(Intent(this@QuranReaderActivity, QuranIndexActivity::class.java))
            }
        }
        findViewById<ImageButton>(R.id.btnMode).apply {
            setColorFilter(palette.gold)
            setOnClickListener { toggleArtwork() }
        }
        findViewById<TextView>(R.id.btnFontSize).apply {
            setTextColor(palette.gold)
            setOnClickListener { showFontPopover(it) }
        }
        findViewById<TextView>(R.id.actMark).apply {
            setTextColor(palette.gold)
            Fonts.body(this, this@QuranReaderActivity, true)
            setOnClickListener { addBookmark() }
        }
        findViewById<TextView>(R.id.actTafsir).apply {
            setTextColor(palette.text)
            Fonts.body(this, this@QuranReaderActivity)
            setOnClickListener { showTafsir(verseSurah, verseAyah) }
        }
        findViewById<TextView>(R.id.actCopy).apply {
            setTextColor(palette.text)
            Fonts.body(this, this@QuranReaderActivity)
            setOnClickListener { copyVerse(verseSurah, verseAyah) }
        }
        findViewById<TextView>(R.id.actShare).apply {
            setTextColor(palette.text)
            Fonts.body(this, this@QuranReaderActivity)
            setOnClickListener { shareVerse(verseSurah, verseAyah) }
        }
        findViewById<TextView>(R.id.actMarks).apply {
            setTextColor(palette.text)
            Fonts.body(this, this@QuranReaderActivity)
            setOnClickListener {
                startActivity(Intent(this@QuranReaderActivity, BookmarksActivity::class.java))
            }
        }
        findViewById<TextView>(R.id.actContinue).apply {
            setTextColor(palette.text)
            Fonts.body(this, this@QuranReaderActivity)
            setOnClickListener {
                Prefs.continuePage = currentPage
                Prefs.continueSurah = QuranPages.surahOfPage(this@QuranReaderActivity, currentPage)
                Prefs.continueTime = System.currentTimeMillis()
                Toast.makeText(
                    this@QuranReaderActivity, R.string.continue_saved, Toast.LENGTH_SHORT
                ).show()
            }
        }
        // On a printed page the script is set by the page itself, so the size control
        // belongs to the written page only.
        findViewById<TextView>(R.id.btnFontSize).visibility =
            if (Prefs.mushafImages) View.GONE else View.VISIBLE
    }

    /** Show both strips for a moment, then let them fade back out of the page. */
    private fun setChrome(show: Boolean) {
        chromeVisible = show
        // The printed sheet carries its own frame, surah band and page number, so nothing
        // is drawn above it. Only the verse actions appear, and only when asked for.
        findViewById<View>(R.id.readerTopBar).visibility = View.GONE
        findViewById<View>(R.id.readerBottomBar).visibility = if (show) View.VISIBLE else View.GONE
        handler.removeCallbacks(hideChrome)
        if (show) handler.postDelayed(hideChrome, 3500)
    }

    /** "Carry on from page 123?" - asked once, and only when the reader opened on its own. */
    private fun offerContinue(explicitTarget: Boolean) {
        val saved = Prefs.continuePage
        if (explicitTarget || saved <= 0 || saved == currentPage) return
        val name = QuranMeta.names[(Prefs.continueSurah.coerceIn(1, QuranMeta.SURAH_COUNT)) - 1]
        handler.postDelayed({
            androidx.appcompat.app.AlertDialog.Builder(this)
                .setMessage(getString(R.string.continue_ask, saved.toString(), name))
                .setPositiveButton(R.string.continue_yes) { _, _ ->
                    currentPage = saved.coerceIn(1, QuranPages.PAGE_COUNT)
                    if (pageMode) pager.setCurrentItem(positionOfPage(currentPage), false)
                }
                .setNegativeButton(R.string.continue_no) { _, _ ->
                    Prefs.continuePage = 0
                }
                .show()
        }, 700L)
    }

    private fun isLandscape(): Boolean =
        resources.configuration.orientation == Configuration.ORIENTATION_LANDSCAPE

    private fun pageOfPosition(position: Int): Int = if (twoPage) position * 2 + 1 else position + 1

    private fun positionOfPage(page: Int): Int = if (twoPage) (page - 1) / 2 else page - 1

    private fun pagerCount(): Int =
        if (twoPage) (QuranPages.PAGE_COUNT + 1) / 2 else QuranPages.PAGE_COUNT

    /** First verse on a printed page. */
    private fun firstVerseOf(page: Int): Pair<Int, Int>? = QuranPages.rangeOf(this, page)?.first

    private fun updateStatus() {
        val name = if (pageMode) {
            QuranMeta.names[QuranPages.surahOfPage(this, currentPage) - 1]
        } else {
            QuranMeta.names[surah - 1]
        }
        status.text = if (pageMode) {
            getString(R.string.reader_status_page, name, currentPage.toString())
        } else {
            getString(R.string.reader_status, name, currentAyah.toString())
        }
    }

    private fun recordReading() {
        val now = System.currentTimeMillis()
        if (now - lastRecorded < 4000L) return
        lastRecorded = now
        val s = if (pageMode) QuranPages.surahOfPage(this, currentPage) else surah
        val a = if (pageMode) (firstVerseOf(currentPage)?.second ?: 1) else currentAyah
        ReadingHistory.record(this, s, a)
        Prefs.quranBookmarkSurah = s
        Prefs.quranBookmarkAyah = a
        // Every page read moves "carry on from here" forward on its own.
        Prefs.continuePage = currentPage
        Prefs.continueSurah = QuranPages.surahOfPage(this, currentPage)
        Prefs.continueTime = now
    }

    /** Printed pages in a pager: the page follows the finger and settles on its own. */
    private fun showPager(animate: Boolean) {
        pageMode = true
        Prefs.quranPageMode = true
        twoPage = Prefs.quranTwoPage && isLandscape()
        readingScroll.visibility = View.GONE
        pager.visibility = View.VISIBLE
        zoomed = false
        pager.isUserInputEnabled = true
        pager.adapter = PagesAdapter()
        pager.setCurrentItem(positionOfPage(currentPage).coerceIn(0, pagerCount() - 1), animate)
        pager.setBackgroundColor(paperColor())
        updateStatus()
    }

    private fun showContinuous() {
        pageMode = false
        Prefs.quranPageMode = false
        pager.visibility = View.GONE
        readingScroll.visibility = View.VISIBLE
        renderContinuous()
        updateStatus()
    }

    /** The sheet's own paper colour, so the screen and the page read as one piece. */
    private fun paperColor(): Int = if (palette.night) 0xFF14110E.toInt() else 0xFFF7F1E4.toInt()

    private fun toggleArtwork() {
        val toArtwork = !Prefs.mushafImages
        Prefs.mushafImages = toArtwork
        // The written page needs a font size; the artwork ignores it.
        if (toArtwork) Prefs.quranFontSize = 0f
        findViewById<TextView>(R.id.btnFontSize).visibility =
            if (toArtwork) View.GONE else View.VISIBLE
        if (pageMode) showPager(false) else showContinuous()
    }

    private inner class PageHolder(val frame: FrameLayout) : RecyclerView.ViewHolder(frame)

    private inner class PagesAdapter : RecyclerView.Adapter<PageHolder>() {
        override fun getItemCount(): Int = pagerCount()

        override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): PageHolder {
            val frame = FrameLayout(this@QuranReaderActivity)
            frame.layoutParams = RecyclerView.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT
            )
            return PageHolder(frame)
        }

        override fun onBindViewHolder(holder: PageHolder, position: Int) {
            val frame = holder.frame
            frame.removeAllViews()
            if (!twoPage) {
                frame.addView(pageView(position + 1))
                return
            }
            val row = LinearLayout(this@QuranReaderActivity).apply {
                orientation = LinearLayout.HORIZONTAL
                layoutParams = FrameLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.MATCH_PARENT
                )
            }
            val first = position * 2 + 1
            for (page in intArrayOf(first, first + 1)) {
                if (page > QuranPages.PAGE_COUNT) {
                    row.addView(View(this@QuranReaderActivity), LinearLayout.LayoutParams(0, 0, 1f))
                    continue
                }
                val cell = FrameLayout(this@QuranReaderActivity)
                cell.addView(pageView(page))
                row.addView(cell, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, 1f))
            }
            frame.addView(row)
        }
    }

    /** One printed page: the published artwork, or the same verses set in the app font. */
    private fun pageView(page: Int): View {
        ensurePage(page)
        return artworkPage(page)
    }

    /** The page and its neighbours come from the site the first time they are needed. */
    private fun ensurePage(page: Int) {
        val pages = com.gprayer.app.core.MushafPages
        if (pages.pageFile(this, page).length() > 2048) return
        status.text = getString(R.string.page_downloading, page.toString())
        Thread {
            val file = pages.fetchPage(this, page)
            for (neighbour in intArrayOf(page + 1, page + 2, page - 1)) {
                if (neighbour in 1..com.gprayer.app.core.MushafPages.PAGE_COUNT) {
                    if (pages.pageFile(this, neighbour).length() <= 2048) pages.fetchPage(this, neighbour)
                }
            }
            runOnUiThread {
                if (file != null) {
                    val position = positionOfPage(page)
                    pager.adapter?.notifyItemChanged(position)
                    updateStatus()
                } else {
                    status.text = getString(R.string.page_download_failed)
                }
            }
        }.start()
    }

    private fun artworkPage(page: Int): View {
        val view = com.gprayer.app.ui.views.MushafPageView(this)
        view.layoutParams = FrameLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT,
            ViewGroup.LayoutParams.MATCH_PARENT
        )
        view.tag = "page_$page"
        view.setPage(this, page, palette.night)
        view.onPageTap = { setChrome(!chromeVisible) }
        view.onPageDoubleTap = { markCurrentPage() }
        view.onAyahClick = { s, a -> openVerse(s, a) }
        view.onZoomChanged = { zoomedIn ->
            zoomed = zoomedIn
            pager.isUserInputEnabled = !zoomedIn
        }
        return view
    }

    private fun writtenPage(page: Int): View {
        val range = QuranPages.rangeOf(this, page) ?: return artworkPage(page)
        val view = TextView(this)
        view.layoutParams = FrameLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT,
            ViewGroup.LayoutParams.MATCH_PARENT
        )
        view.tag = "text_$page"
        view.background = getDrawable(if (palette.night) R.drawable.page_paper_dark else R.drawable.page_paper)
        view.setPadding(dp(14f), dp(14f), dp(14f), dp(14f))
        view.setTextColor(if (palette.night) 0xFFF1E6CE.toInt() else 0xFF2B2118.toInt())
        view.typeface = Fonts.script(this)
        view.setTextSize(TypedValue.COMPLEX_UNIT_SP, textSizeSp)
        view.setLineSpacing(0f, 1.85f)
        view.textDirection = View.TEXT_DIRECTION_RTL
        view.gravity = Gravity.START
        view.justificationMode = Layout.JUSTIFICATION_MODE_INTER_WORD
        view.breakStrategy = Layout.BREAK_STRATEGY_SIMPLE
        view.hyphenationFrequency = Layout.HYPHENATION_FREQUENCY_NONE
        view.text = buildPageLines(range.first, range.second)
        view.post { fitWrittenPage(view) }
        view.setOnTouchListener(writtenTouch(view))
        return view
    }

    /** The written page fills its sheet: the largest size at which the page still fits. */
    private fun fitWrittenPage(view: TextView) {
        val width = view.width - view.paddingLeft - view.paddingRight
        val height = view.height - view.paddingTop - view.paddingBottom
        val text = view.text ?: return
        if (width <= 0 || height <= 0 || text.isEmpty()) return
        val paint = TextPaint(view.paint)
        val scaled = resources.displayMetrics.scaledDensity
        var low = 9f
        var high = 34f
        var best = low
        repeat(9) {
            val mid = (low + high) / 2f
            paint.textSize = mid * scaled
            val layout = StaticLayout.Builder.obtain(text, 0, text.length, paint, width)
                .setLineSpacing(0f, 1.85f)
                .setBreakStrategy(Layout.BREAK_STRATEGY_SIMPLE)
                .setHyphenationFrequency(Layout.HYPHENATION_FREQUENCY_NONE)
                .setJustificationMode(Layout.JUSTIFICATION_MODE_INTER_WORD)
                .build()
            if (layout.height <= height) {
                best = mid
                low = mid
            } else {
                high = mid
            }
        }
        view.setTextSize(TypedValue.COMPLEX_UNIT_SP, best)
    }

    /**
     * The page flows as one justified paragraph: the TextView does the line breaking with
     * the very paint it draws with, so no line can overflow and re-wrap.
     */
    private fun buildPageLines(start: Pair<Int, Int>, end: Pair<Int, Int>): SpannableStringBuilder {
        val builder = SpannableStringBuilder()
        var first = true
        var s = start.first
        var from = start.second
        while (s <= end.first) {
            val verses = try {
                QuranDisplay.surah(this, s)
            } catch (e: Exception) {
                emptyList()
            }
            if (verses.isEmpty()) break
            val last = if (s == end.first) end.second.coerceAtMost(verses.size) else verses.size
            if (from <= last) {
                for (n in from..last) {
                    val text = QuranDisplay.stripBasmala(this, s, n, verses[n - 1])
                    if (!first) builder.append(" ")
                    first = false
                    val fromIndex = builder.length
                    builder.append(text)
                    val toIndex = builder.length
                    builder.setSpan(AyahClick(s, n), fromIndex, toIndex, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
                    if (highlightAyah > 0 && n == highlightAyah && s == surah) {
                        builder.setSpan(
                            BackgroundColorSpan(0x33C8A96B),
                            fromIndex, toIndex, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE
                        )
                    }
                    builder.append(" ")
                    val markStart = builder.length
                    builder.append("\u200F\u06DD").append(Digits.of(n))
                    builder.setSpan(AyahClick(s, n), markStart, builder.length, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
                }
            }
            s++
            from = 1
        }
        return builder
    }

    /** On a written page a tap opens the verse under the finger; a tap on the margin asks
     *  for the strips. Nothing is consumed, so the page still scrolls. */
    private var downX = 0f
    private var downY = 0f
    private var downAt = 0L

    private fun writtenTouch(view: TextView): View.OnTouchListener {
        val detector = android.view.GestureDetector(this, object : android.view.GestureDetector.SimpleOnGestureListener() {
            override fun onSingleTapConfirmed(e: MotionEvent): Boolean {
                val span = ayahAt(view, e.x, e.y)
                if (span != null) openVerse(span.surah, span.number) else setChrome(!chromeVisible)
                return true
            }

            override fun onDoubleTap(e: MotionEvent): Boolean {
                markCurrentPage()
                return true
            }
        })
        return View.OnTouchListener { _, event ->
            // The page never consumes a drag, so scrolling and the pager still work.
            detector.onTouchEvent(event)
            false
        }
    }

    /** Marks the page on screen, and says so. */
    private fun markCurrentPage() {
        val page = currentPage.coerceIn(1, QuranPages.PAGE_COUNT)
        val surah = QuranPages.surahOfPage(this, page)
        val ayah = firstVerseOf(page)?.second ?: 1
        ReadingHistory.addMark(this, surah, ayah)
        Prefs.continuePage = page
        Prefs.continueSurah = surah
        Prefs.continueTime = System.currentTimeMillis()
        Toast.makeText(this, R.string.bookmark_saved, Toast.LENGTH_SHORT).show()
    }

    /** The verse under a point on a written page, from the layout's own line and offset. */
    private fun ayahAt(view: TextView, x: Float, y: Float): AyahClick? {
        val layout = view.layout ?: return null
        if (layout.lineCount == 0) return null
        val line = layout.getLineForVertical(y.toInt().coerceIn(0, (view.height - 1).coerceAtLeast(0)))
        val length = view.text?.length ?: return null
        val offset = layout.getOffsetForHorizontal(line, x).coerceIn(0, (length - 1).coerceAtLeast(0))
        val text = view.text as? Spanned ?: return null
        return text.getSpans(offset, offset, AyahClick::class.java).firstOrNull()
    }

    private inner class AyahClick(val surah: Int, val number: Int) : android.text.style.ClickableSpan() {
        override fun onClick(widget: View) {
            openVerse(surah, number)
        }

        override fun updateDrawState(ds: android.text.TextPaint) {
            ds.color = readingText.currentTextColor
            ds.isUnderlineText = false
        }
    }

    /** A verse, wherever it was tapped: remember it, then show its commentary. */
    private fun openVerse(surahNumber: Int, ayahNumber: Int) {
        verseSurah = surahNumber
        verseAyah = ayahNumber
        if (surahNumber == surah) currentAyah = ayahNumber
        updateStatus()
        showAyah(surahNumber, ayahNumber)
    }

    private fun verseText(surahNumber: Int, ayahNumber: Int): String {
        val verses = try {
            QuranDisplay.surah(this, surahNumber)
        } catch (e: Exception) {
            emptyList()
        }
        val raw = verses.getOrNull(ayahNumber - 1) ?: return ""
        return QuranDisplay.stripBasmala(this, surahNumber, ayahNumber, raw)
    }

    private fun dp(value: Float): Int = (value * resources.displayMetrics.density).toInt()

    private fun addBookmark() {
        val s = verseSurah
        val a = verseAyah.coerceAtLeast(1)
        if (ReadingHistory.hasMark(this, s, a)) {
            Toast.makeText(this, R.string.bookmark_exists, Toast.LENGTH_SHORT).show()
            return
        }
        ReadingHistory.addMark(this, s, a)
        Toast.makeText(this, R.string.bookmark_added, Toast.LENGTH_SHORT).show()
    }

    private fun copyVerse(surahNumber: Int, ayahNumber: Int) {
        val text = verseText(surahNumber, ayahNumber)
        if (text.isBlank()) return
        val clipboard = getSystemService(android.content.ClipboardManager::class.java)
        clipboard?.setPrimaryClip(
            android.content.ClipData.newPlainText(
                QuranMeta.names[surahNumber - 1],
                "$text\n(${QuranMeta.names[surahNumber - 1]}: $ayahNumber)"
            )
        )
        Toast.makeText(this, R.string.copied, Toast.LENGTH_SHORT).show()
    }

    private fun shareVerse(surahNumber: Int, ayahNumber: Int) {
        val text = verseText(surahNumber, ayahNumber)
        if (text.isBlank()) return
        ShareCard.shareAyah(this, palette, QuranMeta.names[surahNumber - 1], ayahNumber, text)
    }

    /** The commentary for one verse, on its own, so the page is not covered by a list. */
    private fun showTafsir(surahNumber: Int, ayahNumber: Int) {
        val density = resources.displayMetrics.density
        val content = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding((20 * density).toInt(), (8 * density).toInt(), (20 * density).toInt(), (4 * density).toInt())
        }
        content.addView(TextView(this).apply {
            text = getString(R.string.share_card_ayah, QuranMeta.names[surahNumber - 1], ayahNumber)
            textSize = 16f
            setTextColor(palette.gold)
            typeface = Fonts.bold(this@QuranReaderActivity)
        })
        val verse = verseText(surahNumber, ayahNumber)
        if (verse.isNotBlank()) {
            content.addView(TextView(this).apply {
                text = verse
                textSize = 18f
                setTextColor(palette.gold)
                typeface = Fonts.script(this@QuranReaderActivity)
                setLineSpacing(dp(5f).toFloat(), 1.3f)
                setPadding(0, dp(6f), 0, dp(4f))
            })
        }
        content.addView(TextView(this).apply {
            text = getString(R.string.tafsir_title)
            textSize = 12.5f
            setTextColor(palette.muted)
            typeface = Fonts.bold(this@QuranReaderActivity)
            setPadding(0, dp(10f), 0, dp(2f))
        })
        content.addView(TextView(this).apply {
            val tafsir = com.gprayer.app.core.TafsirRepository.of(this@QuranReaderActivity, surahNumber, ayahNumber)
            text = tafsir.ifBlank { getString(R.string.tafsir_missing) }
            textSize = 15f
            setTextColor(palette.text)
            typeface = Fonts.script(this@QuranReaderActivity)
            setLineSpacing(dp(5f).toFloat(), 1.25f)
        })
        val scroll = android.widget.ScrollView(this)
        scroll.addView(content)
        val dialog = androidx.appcompat.app.AlertDialog.Builder(this)
            .setView(scroll)
            .setNegativeButton(R.string.close, null)
            .create()
        dialog.show()
        dialog.window?.setBackgroundDrawable(panelBackground())
    }

    private fun panelBackground(): android.graphics.drawable.GradientDrawable {
        val density = resources.displayMetrics.density
        return android.graphics.drawable.GradientDrawable().apply {
            cornerRadius = 18 * density
            setColor(palette.card)
            setStroke((1 * density).toInt(), palette.stroke)
        }
    }

    /** A verse sheet: the text, its commentary, and what can be done with it. */
    private fun showAyah(surahNumber: Int, ayahNumber: Int) {
        val density = resources.displayMetrics.density
        val content = LinearLayout(this)
        content.orientation = LinearLayout.VERTICAL
        content.setPadding((20 * density).toInt(), (10 * density).toInt(), (20 * density).toInt(), (6 * density).toInt())

        val reference = TextView(this)
        reference.text = getString(R.string.share_card_ayah, QuranMeta.names[surahNumber - 1], ayahNumber)
        reference.textSize = 17f
        reference.setTextColor(palette.gold)
        reference.typeface = Fonts.bold(this)
        reference.setPadding(0, 0, 0, dp(6f))
        content.addView(reference)

        val verse = TextView(this)
        verse.text = verseText(surahNumber, ayahNumber)
        verse.textSize = 20f
        verse.setTextColor(palette.gold)
        verse.typeface = Fonts.script(this)
        verse.setLineSpacing(dp(6f).toFloat(), 1.3f)
        content.addView(verse)

        val tafsirTitle = TextView(this)
        tafsirTitle.text = getString(R.string.tafsir_title)
        tafsirTitle.textSize = 12.5f
        tafsirTitle.setTextColor(palette.muted)
        tafsirTitle.typeface = Fonts.bold(this)
        tafsirTitle.setPadding(0, dp(12f), 0, dp(2f))
        content.addView(tafsirTitle)

        val tafsirText = TextView(this)
        val tafsir = com.gprayer.app.core.TafsirRepository.of(this, surahNumber, ayahNumber)
        tafsirText.text = tafsir.ifBlank { getString(R.string.tafsir_missing) }
        tafsirText.textSize = 15f
        tafsirText.setTextColor(palette.text)
        tafsirText.typeface = Fonts.script(this)
        tafsirText.setLineSpacing(dp(5f).toFloat(), 1.25f)
        content.addView(tafsirText)

        val scroll = android.widget.ScrollView(this)
        scroll.addView(content)
        scroll.layoutParams = LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT,
            (320 * density).toInt()
        )

        val dialog = androidx.appcompat.app.AlertDialog.Builder(this)
            .setView(scroll)
            .setPositiveButton(R.string.copy_text) { _, _ -> copyVerse(surahNumber, ayahNumber) }
            .setNeutralButton(R.string.share_as_image) { _, _ -> shareVerse(surahNumber, ayahNumber) }
            .setNegativeButton(R.string.close, null)
            .create()
        dialog.show()
        dialog.window?.setBackgroundDrawable(panelBackground())
    }

    /** Quick size control for the written page, bound to the same value as Settings. */
    private var popupValue: TextView? = null
    private var popupBar: android.widget.ProgressBar? = null

    private fun showFontPopover(anchor: View) {
        val density = resources.displayMetrics.density
        val panel = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding((14 * density).toInt(), (10 * density).toInt(), (14 * density).toInt(), (10 * density).toInt())
            setBackgroundColor(palette.card)
        }
        val row = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        val minus = TextView(this).apply {
            text = "−"; textSize = 22f; gravity = Gravity.CENTER
            setTextColor(palette.muted)
            setOnClickListener { stepFont(-1f) }
        }
        val value = TextView(this).apply {
            text = textSizeSp.toInt().toString(); textSize = 17f
            gravity = Gravity.CENTER; setTextColor(palette.text)
        }
        val plus = TextView(this).apply {
            text = "+"; textSize = 22f; gravity = Gravity.CENTER
            setTextColor(palette.muted)
            setOnClickListener { stepFont(1f) }
        }
        val tap = (48 * density).toInt()
        listOf(minus, plus).forEach { it.layoutParams = LinearLayout.LayoutParams(tap, tap) }
        value.layoutParams = LinearLayout.LayoutParams((56 * density).toInt(), tap)
        row.addView(plus)
        row.addView(value)
        row.addView(minus)
        val bar = android.widget.ProgressBar(this, null, android.R.attr.progressBarStyleHorizontal).apply {
            max = 28; progress = (textSizeSp - 10f).toInt().coerceIn(0, 28)
        }
        panel.addView(row)
        panel.addView(bar, LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT, (4 * density).toInt()))
        val popup = android.widget.PopupWindow(
            panel,
            (170 * density).toInt(),
            ViewGroup.LayoutParams.WRAP_CONTENT,
            true
        ).apply {
            setBackgroundDrawable(panelBackground())
            elevation = 12 * density
        }
        popup.showAsDropDown(anchor, 0, (4 * density).toInt())
        popupValue = value
        popupBar = bar
    }

    /** One step: apply, save, and re-set the pages so every page keeps its own fit. */
    private fun stepFont(delta: Float) {
        textSizeSp = (textSizeSp + delta).coerceIn(10f, 38f)
        Prefs.quranFontSize = textSizeSp
        popupValue?.text = textSizeSp.toInt().toString()
        popupBar?.progress = (textSizeSp - 10f).toInt().coerceIn(0, 28)
        if (!pageMode) {
            renderContinuous()
        } else if (!Prefs.mushafImages) {
            pager.adapter = PagesAdapter()
        }
    }

    /** The whole surah as one justified block, verses running on, numbers inside the text. */
    private fun renderContinuous() {
        val builder = SpannableStringBuilder()
        val meta = getString(if (QuranMeta.meccan[surah - 1]) R.string.meccan else R.string.medinan) +
            " · " + getString(R.string.verses_count, QuranMeta.ayahCounts[surah - 1])
        val metaStart = builder.length
        builder.append(meta)
        builder.setSpan(
            android.text.style.ForegroundColorSpan(palette.muted),
            metaStart, builder.length, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE
        )
        builder.setSpan(
            android.text.style.AbsoluteSizeSpan((textSizeSp * 0.62f).toInt(), true),
            metaStart, builder.length, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE
        )
        builder.setSpan(
            android.text.style.AlignmentSpan.Standard(Layout.Alignment.ALIGN_CENTER),
            metaStart, builder.length, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE
        )
        builder.append("\n")
        if (surah != 1 && surah != 9) {
            val basmalaStart = builder.length
            builder.append("بِسْمِ اللَّهِ الرَّحْمَٰنِ الرَّحِيمِ")
            builder.setSpan(
                android.text.style.ForegroundColorSpan(palette.gold),
                basmalaStart, builder.length, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE
            )
            builder.setSpan(
                android.text.style.AlignmentSpan.Standard(Layout.Alignment.ALIGN_CENTER),
                basmalaStart, builder.length, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE
            )
            builder.append("\n")
        }
        for ((index, raw) in ayahs.withIndex()) {
            val number = index + 1
            val text = QuranDisplay.stripBasmala(this, surah, number, raw)
            val start = builder.length
            builder.append(text)
            builder.setSpan(AyahClick(surah, number), start, builder.length, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
            builder.append("\u200F").append("\u06DD").append(Digits.of(number)).append("\u00A0\u00A0")
        }
        readingText.text = builder
        readingText.textSize = textSizeSp
        readingText.setLineSpacing(dp(8f).toFloat(), 1.5f)
        installContinuousTouch()
    }

    private var pressDownAt = 0L
    private var pressX = 0f
    private var pressY = 0f

    /** A tap opens the verse under the finger; nothing is consumed, so the page scrolls. */
    private fun installContinuousTouch() {
        readingText.movementMethod = null
        readingText.setOnTouchListener { _, event ->
            when (event.actionMasked) {
                MotionEvent.ACTION_DOWN -> {
                    pressDownAt = System.currentTimeMillis()
                    pressX = event.x
                    pressY = event.y
                }
                MotionEvent.ACTION_UP -> {
                    val quick = System.currentTimeMillis() - pressDownAt < 450L
                    val still = kotlin.math.abs(event.x - pressX) <= dp(16f) &&
                        kotlin.math.abs(event.y - pressY) <= dp(16f)
                    if (quick && still) {
                        val span = ayahAt(readingText, event.x, event.y)
                        if (span != null) {
                            openVerse(span.surah, span.number)
                        } else {
                            setChrome(!chromeVisible)
                        }
                    }
                }
            }
            false
        }
    }

    /** The floating pill: the mushaf, the times, the tools, and the one settings page. */
    private fun wirePillNav(isHome: Boolean) {
        val pill = findViewById<View>(R.id.pillNav) ?: return
        pill.findViewById<ImageButton>(R.id.pillMushaf).apply {
            setColorFilter(palette.gold)
            setOnClickListener { if (!pageMode) showPager(false) }
        }
        pill.findViewById<ImageButton>(R.id.pillTimes).apply {
            setColorFilter(palette.muted)
            setOnClickListener {
                startActivity(
                    Intent(this@QuranReaderActivity, MainActivity::class.java)
                        .putExtra(MainActivity.EXTRA_STAY, true)
                )
                if (isHome) finish()
            }
        }
        pill.findViewById<ImageButton>(R.id.pillSettings).apply {
            setColorFilter(palette.muted)
            setOnClickListener { startActivity(Intent(this@QuranReaderActivity, SettingsActivity::class.java)) }
        }
    }

    override fun onDestroy() {
        handler.removeCallbacks(hideChrome)
        super.onDestroy()
    }
}
