package com.gprayer.app.ui

import android.content.Intent
import android.content.res.Configuration
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.util.TypedValue
import android.view.GestureDetector
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import android.widget.FrameLayout
import android.widget.ImageButton
import android.widget.LinearLayout
import android.widget.ProgressBar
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

    /** The page carries the home button instead of an arrow. */
    override val showsBackArrow: Boolean = false


    companion object {
        const val EXTRA_SURAH = "surah"
        const val EXTRA_AYAH = "ayah"
        const val EXTRA_PAGE = "page"

        /** Opened as the app's home screen: the pill carries navigation. */
        const val EXTRA_HOME = "reader_home"
    }

    private lateinit var palette: Palette
    private lateinit var pager: ViewPager2
    private lateinit var pageList: RecyclerView
    private lateinit var status: TextView

    private var pageMode = false
    private var twoPage = false
    private var currentPage = 1
    private var surah = 1
    private var currentAyah = 1
    /** The verse the bottom bar acts on: the last one tapped, or the page's first verse. */
    private var verseSurah = 1
    private var verseAyah = 1
    private var lastRecorded = 0L
    /** The page the «أكمل قراءتك» widget was last given; -1 before the first push. */
    private var widgetPage = -1
    private var chromeVisible = false
    private var zoomed = false
    /** When the last pinch ended: a swipe right after it is the end of the zoom, not a page turn. */
    private var lastZoomAt = 0L
    private val handler = Handler(Looper.getMainLooper())
    private val hideChrome = Runnable { setChrome(false) }

    // SPEC: reader v19 — the floating toolbar, the recitation bar and the one tools sheet.
    private lateinit var toolbar: View
    private lateinit var recitationBar: View
    private lateinit var sheet: View
    private lateinit var sheetScrim: View
    private lateinit var drawer: View
    private lateinit var drawerScrim: View
    private lateinit var drawerItems: android.widget.LinearLayout
    private var drawerOpen = false

    /** The drawer's eight doors, in the order the reader meets them. */
    private val DRAWER_TABS = intArrayOf(
        ReaderSheet.TAB_KHATMA, ReaderSheet.TAB_HIFZ, ReaderSheet.TAB_TAJWEED,
        -1, -1, -1,
        ReaderSheet.TAB_MARKS, ReaderSheet.TAB_SETTINGS
    )
    private val DRAWER_LABELS = intArrayOf(
        R.string.sheet_title_khatma, R.string.sheet_title_hifz, R.string.sheet_title_tajweed,
        R.string.sheet_setting_translation, R.string.tafsir_tab_tafsir, R.string.reader_index,
        R.string.sheet_title_marks, R.string.sheet_tab_settings
    )
    private lateinit var sheetBody: FrameLayout
    private var sheetTab = ReaderSheet.TAB_SETTINGS
    private var readerSheet: ReaderSheet? = null
    private var recitation: com.gprayer.app.core.RecitationController? = null
    private var listenPanel: com.gprayer.app.ui.RecitationBarView? = null
    private var tafsirOverlay: View? = null
    private var autoScrollOn = false
    /** The part of a pixel the last tick could not spend; the strip never loses it. */
    private var autoCarry = 0f

    /**
     * SPEC: the user's decision (20 Dec) - the continuous strip moves by itself at a speed the
     * reader sets from the tools sheet. The tick is short and the step is a few pixels, so the
     * text glides down instead of jumping a screenful at a time.
     */
    private val autoTick = object : Runnable {
        override fun run() {
            if (!autoScrollOn) return
            step()
            handler.postDelayed(this, tickMs())
        }
    }

    /** A gliding strip is ticked every frame; a page turn is one page per tick. */
    private fun tickMs(): Long = if (Prefs.quranContinuous) 33L else intervalMs()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_quran_reader)
        palette = Palette.of(this)
        applyPaletteToStatusBar()
        // SPEC: the printed page's layout is read here, before the first page is bound, so the
        // reader never shows a flowing page and then swaps to the printed one.
        com.gprayer.app.core.MushafLayout.prefetch(this)

        surah = intent.getIntExtra(EXTRA_SURAH, 1).coerceIn(1, QuranMeta.SURAH_COUNT)
        val startAyah = intent.getIntExtra(EXTRA_AYAH, 1).coerceIn(1, QuranMeta.ayahCounts[surah - 1])
        val startPage = intent.getIntExtra(EXTRA_PAGE, 0)

        verseSurah = surah
        verseAyah = startAyah
        currentAyah = startAyah

        status = findViewById(R.id.readerStatus)
        Fonts.body(status, this, true)

        pager = findViewById(R.id.pagePager)
        pageList = findViewById(R.id.pageList)
        pageList.layoutManager = androidx.recyclerview.widget.LinearLayoutManager(this)
        // SPEC: the strip keeps the page on screen and the two either side of it, so a scroll
        // never waits for a page to be built, and a jump between two juz lands on a page that is
        // already there.
        pageList.setItemViewCacheSize(3)
        pageList.itemAnimator = null
        pageList.adapter = ContinuousAdapter()
        // SPEC: the place is the same in both modes — scrolling moves the page, turning keeps it.
        // SPEC: a sideways swipe turns the page. The pager does this by itself; the continuous
        // list is vertical, so its own swipe has to be read here. Right to left is the next page.
        val sideways = GestureDetector(this, object : GestureDetector.SimpleOnGestureListener() {
            override fun onDown(e: MotionEvent): Boolean = false
            override fun onFling(from: MotionEvent?, to: MotionEvent, vx: Float, vy: Float): Boolean {
                if (from == null) return false
                val dx = to.x - from.x
                val dy = to.y - from.y
                // Two fingers are a zoom, not a page turn.
                if (zoomed || System.currentTimeMillis() - lastZoomAt < 400L) return false
                if (Math.abs(dx) < dp(56f) || Math.abs(dx) < Math.abs(dy) * 1.4f) return false
                turnPage(if (dx < 0) 1 else -1)
                return true
            }
        })
        pageList.setOnTouchListener { _, event ->
            if (!zoomed) sideways.onTouchEvent(event)
            stopAutoScroll()
            false
        }
        pager.setOnTouchListener { _, _ -> stopAutoScroll(); false }
        pageList.addOnScrollListener(object : RecyclerView.OnScrollListener() {
            override fun onScrolled(list: RecyclerView, dx: Int, dy: Int) {
                val manager = list.layoutManager as? androidx.recyclerview.widget.LinearLayoutManager ?: return
                val first = manager.findFirstVisibleItemPosition()
                if (first >= 0) currentPage = (first + 1).coerceIn(1, QuranPages.PAGE_COUNT)
            }
        })
        pager.offscreenPageLimit = 1
        pager.registerOnPageChangeCallback(object : ViewPager2.OnPageChangeCallback() {
            override fun onPageSelected(position: Int) {
                val page = pageOfPosition(position)
                if (page == currentPage && pageMode) return
                currentPage = page
                Prefs.quranLastPage = page
                attachListening()
                paintReadingProgress()
                val first = firstVerseOf(page)
                if (first != null) {
                    verseSurah = first.first
                    verseAyah = first.second
                    currentAyah = first.second
                }
                updateStatus()
                recordReading()
                autoMark()
            }
        })

        wireBack()
        wireChrome()
        wireReaderV19()

        // One reader, one pagination: the 604 pages of the mushaf, whether the page is
        // shown as artwork or set in the app font.
        pageMode = true
        currentPage = Prefs.quranLastPage.coerceIn(1, QuranPages.PAGE_COUNT)
        if (startPage > 0) {
            currentPage = startPage.coerceIn(1, QuranPages.PAGE_COUNT)
        } else {
            currentPage = QuranPages.pageOf(this, surah, startAyah)
        }
        showPager(false)
        // SPEC: the floating toolbar is visible from the first frame — a reader who has never
        // seen this screen must not have to guess that a tap reveals it. It still hides on a
        // page tap and after a few seconds, exactly as before.
        setChrome(true)
        // SPEC: edge to edge - the top row takes the status bar's height so the buttons are never
        // drawn under it. Only the row moves; the page keeps the whole screen.
        applyTopInset(findViewById(R.id.readerTopRow))
        attachListening()
        paintReadingProgress()
        offerContinue(intent.hasExtra(EXTRA_PAGE) || intent.hasExtra(EXTRA_AYAH))
        recordReading()
    }

    /** The two strips: the index and where you are on top, the verse actions below. */
    /** Back leaves the page for the Quran, not the whole app. */
    private fun wireBack() {
        onBackPressedDispatcher.addCallback(this, object : androidx.activity.OnBackPressedCallback(true) {
            override fun handleOnBackPressed() {
                // SPEC: back closes what is open over the page before it leaves it - the drawer,
                // then the sheet - and only then goes to the screen that opened the reader. It
                // never opens the index: that is the index button's job.
                if (drawerOpen) {
                    closeDrawer()
                    return
                }
                if (isSheetOpen()) {
                    closeSheet()
                    return
                }
                finish()
            }
        })
    }

    private fun wireChrome() {
        // SPEC: reader v19 — no buttons in the header: one thin line, and the page below it.
        findViewById<View>(R.id.readerStatus)?.visibility = View.VISIBLE
    }

    /**
     * SPEC: reader v19 — the toolbar and the recitation bar come and go together, and both
     * float over the page: nothing above or below the text ever changes height.
     */
    internal fun setChrome(show: Boolean) {
        val changed = chromeVisible != show
        chromeVisible = show
        val strips = listOf(
            toolbar, recitationBar,
            findViewById<View>(R.id.readerTopBar),
            findViewById<View>(R.id.toolHome)
        )
        handler.removeCallbacks(hideChrome)
        if (show) {
            for (view in strips) {
                view.visibility = if (view === recitationBar && !Prefs.quranShowRecitationBar) {
                    View.GONE
                } else {
                    View.VISIBLE
                }
                if (changed) {
                    // SPEC: v20 — fade with an 8dp rise, 200ms ease-out, never a snap.
                    view.alpha = 0f
                    view.translationY = 8f * resources.displayMetrics.density
                    view.animate().alpha(1f).translationY(0f).setDuration(200L).start()
                }
            }
            findViewById<View>(R.id.readerStatus).visibility = View.VISIBLE
            findViewById<View>(R.id.chromeHandle)?.visibility = View.GONE
            // SPEC: v20 — three seconds of stillness, then the page is alone again.
            handler.postDelayed(hideChrome, 3000L)
        } else {
            for (view in strips) {
                if (changed) {
                    view.animate().alpha(0f).translationY(8f * resources.displayMetrics.density)
                        .setDuration(200L).withEndAction { view.visibility = View.GONE }.start()
                } else {
                    view.visibility = View.GONE
                }
            }
            findViewById<View>(R.id.readerStatus).visibility = View.INVISIBLE
            findViewById<View>(R.id.chromeHandle)?.visibility = View.VISIBLE
        }
    }

    /** "Carry on from page 123?" - asked once, and only when the reader opened on its own. */
    private fun offerContinue(explicitTarget: Boolean) {
        val saved = Prefs.continuePage
        if (explicitTarget || saved <= 0 || saved == currentPage) return
        val name = QuranMeta.name(Prefs.continueSurah.coerceIn(1, QuranMeta.SURAH_COUNT))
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

    /** A tablet has the width for two facing pages in either posture. */
    private fun isTablet(): Boolean = resources.configuration.smallestScreenWidthDp >= 600

    /** SPEC: two facing pages — a phone held sideways, or a tablet any way up. */
    private fun spreadFits(): Boolean = isLandscape() || isTablet()

    /**
     * The spread is a setting the reader turns on, but it can only open where the screen is
     * wide enough. Re-read on every reload, so turning the tablet or the phone takes effect
     * without leaving the reader.
     */
    private fun applySpread() {
        twoPage = Prefs.quranTwoPage && spreadFits()
    }

    private fun pageOfPosition(position: Int): Int =
        if (twoPage) com.gprayer.app.core.ReaderSpread.firstPage(position) else position + 1

    private fun positionOfPage(page: Int): Int =
        if (twoPage) com.gprayer.app.core.ReaderSpread.positionOf(page) else page - 1

    private fun pagerCount(): Int =
        if (twoPage) com.gprayer.app.core.ReaderSpread.count(QuranPages.PAGE_COUNT) else QuranPages.PAGE_COUNT

    /** First verse on a printed page. */
    private fun firstVerseOf(page: Int): Pair<Int, Int>? = QuranPages.rangeOf(this, page)?.first

    private fun updateStatus() {
        val name = if (pageMode) {
            QuranMeta.name(QuranPages.surahOfPage(this, currentPage))
        } else {
            QuranMeta.name(surah)
        }
        // SPEC (the user's decision, 20 Dec): the top row carries the surah's name and nothing
        // else. The page's number is already on the page, in its own medallion under the frame,
        // and a second copy up here only took the room the name needs.
        status.text = if (pageMode) {
            name
        } else {
            getString(R.string.reader_status, name, Digits.of(currentAyah))
        }
        // The recitation bar's own position line is the same position: it used to keep whatever
        // verse the reader was opened on, so a page 562 sheet still said الفاتحة · الآية ١.
        paintBar()
    }

    /**
     * SPEC (the user's decision, 20 Dec): the page number is always on screen. A long surah name
     * gives way first - the label drops the word «صفحة», then shortens the name itself - so the
     * reader never sees «الملك · صفحة ...» with the number missing.
     */
    private var statusQueued = false

    /** The width the status label was last fitted to, so a layout pass re-fits it exactly once. */
    private var statusFittedWidth = -1

    private fun statusLabel(name: String, number: String): String {
        val full = getString(R.string.reader_status_page, name, number)
        val width = status.width - status.paddingLeft - status.paddingRight
        if (width <= 0) {
            // The row has not been laid out yet, so the width is unknown. Ask again once it has
            // a width instead of setting a label that will be cut with an ellipsis.
            if (!statusQueued) {
                statusQueued = true
                status.addOnLayoutChangeListener(object : View.OnLayoutChangeListener {
                    override fun onLayoutChange(
                        v: View, l: Int, t: Int, r: Int, b: Int,
                        ol: Int, ot: Int, or: Int, ob: Int
                    ) {
                        v.removeOnLayoutChangeListener(this)
                        statusQueued = false
                        updateStatus()
                    }
                })
            }
            return full
        }
        statusFittedWidth = width
        val paint = android.text.TextPaint(status.paint)
        // A margin is kept back: the row shares its width with the reader's own buttons, and a
        // label measured to the last pixel comes out with an ellipsis in the running app.
        val room = (width * 0.86f).toInt()
        if (paint.measureText(full) <= room) return full
        val compact = name + " · " + number
        if (paint.measureText(compact) <= room) return compact
        var cut = name.length
        while (cut > 1 && paint.measureText(name.take(cut) + "… · " + number) > room) cut--
        return name.take(cut) + "… · " + number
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
        // SPEC: the user's request (19 Dec) - the «أكمل قراءتك» widget follows the position.
        // The redraw runs off the main thread and only when the page really changed: turning a
        // page must never wait for a launcher update, and a still page never redraws at all.
        if (widgetPage != currentPage) {
            widgetPage = currentPage
            val app = applicationContext
            Thread {
                try {
                    com.gprayer.app.widget.ContinueWidgetProvider.refreshAll(app)
                } catch (e: Exception) {
                    // A launcher that refuses the update keeps the card it already shows.
                }
            }.apply { isDaemon = true }.start()
        }
    }

    /** The 604 pages in a pager: the page follows the finger and settles on its own. */
    private fun showPager(animate: Boolean) {
        pageMode = true
        Prefs.quranPageMode = true
        applySpread()
        applyReadingMode()
        pager.visibility = if (Prefs.quranContinuous) View.GONE else View.VISIBLE
        zoomed = false
        pager.isUserInputEnabled = !Prefs.quranContinuous && !::curl.isInitialized
        pager.adapter = PagesAdapter()
        pager.setCurrentItem(positionOfPage(currentPage).coerceIn(0, pagerCount() - 1), animate)
        installCurl()
        pager.setBackgroundColor(paperColor())
        updateStatus()
    }

    /** The sheet's own paper colour, so the screen and the page read as one piece. */
    private fun paperColor(): Int = com.gprayer.app.core.MushafStyle.paper(this, palette.night)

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
                // SPEC: the mushaf opens right to left in every language, so the lower page
                // number always sits on the right even in the English interface.
                layoutDirection = View.LAYOUT_DIRECTION_RTL
                layoutParams = FrameLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.MATCH_PARENT
                )
            }
            val first = com.gprayer.app.core.ReaderSpread.firstPage(position)
            addSpreadPage(row, first)
            // The fold: one hairline in the outline colour, never a shadow.
            row.addView(fold(), LinearLayout.LayoutParams(dp(1f).coerceAtLeast(1), ViewGroup.LayoutParams.MATCH_PARENT))
            addSpreadPage(row, first + 1)
            frame.addView(row)
        }
    }

    /** One side of the spread; the blank side at the end of the book keeps the pair aligned. */
    private fun addSpreadPage(row: LinearLayout, page: Int) {
        if (page > QuranPages.PAGE_COUNT) {
            row.addView(
                View(this),
                LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, 1f)
            )
            return
        }
        val cell = FrameLayout(this)
        cell.addView(pageView(page))
        row.addView(cell, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, 1f))
    }

    /** The fold between two facing pages: 1dp of the outline colour, drawn, not raised. */
    private fun fold(): View {
        val view = View(this)
        view.setBackgroundColor(palette.divider)
        return view
    }

    /** One page of the mushaf: the published artwork, or the same verses set in the app font. */
    /**
     * SPEC: the user's decision (20 Dec) - a page whose own QCF font is on the phone is drawn
     * with that font, word by word. Every other page is the Unicode page: the same words in the
     * app's font. A page is never drawn with a font that is not the one it was printed with.
     */
    private fun pageView(page: Int): View =
        if (com.gprayer.app.core.QcfFonts.isReady(this, page) &&
            com.gprayer.app.core.QcfGlyphs.has(this, page)
        ) {
            qcfPage(page)
        } else {
            // SPEC: the reader always shows a mushaf. The page whose own font is missing is drawn
            // in the Unicode layer, and a thin bar above it - a row of the page's own layout, never
            // a layer over the text - says what is being fetched and how far it has gone. The
            // download runs by itself; the page becomes the printed page the moment the pack lands.
            fontPackPage(page)
        }

    /**
     * SPEC (the user's decision, 20 Dec): the Unicode page with a thin bar above it while that
     * page's own font downloads. The bar is a row of this column, so it never covers a line of the
     * page and never takes a tap meant for a verse.
     */
    private fun fontPackPage(page: Int): View {
        val column = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            layoutParams = FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT
            )
            tag = "font_pack_page"
        }
        column.addView(
            fontPackBar(page),
            LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            )
        )
        column.addView(
            writtenPage(page),
            LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f)
        )
        return column
    }

    /**
     * SPEC (the user's decision, 20 Dec): a thin bar over the Unicode page while the page's own
     * font downloads. It starts by itself, shows the percentage, and offers itself again if the
     * download fails. The page underneath is never empty and never waits for a tap.
     */
    private fun fontPackBar(pageNumber: Int): View {
        val pack = com.gprayer.app.core.QcfFonts.packOf(this, pageNumber)
        if (pack == null || pack.bytes <= 0L) {
            // Nothing to fetch means no bar at all: a rule of the page's own width would read as
            // a broken state over a page that is complete as it stands.
            return View(this).apply { layoutParams = LinearLayout.LayoutParams(0, 0) }
        }
        val sizeMb = String.format(java.util.Locale.US, "%.0f", pack.bytes / 1048576.0)
        val bar = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(12f), dp(7f), dp(12f), dp(7f))
            background = android.graphics.drawable.GradientDrawable().apply {
                cornerRadius = dp(12f).toFloat()
                setColor(palette.card)
                setStroke(dp(1f), palette.stroke)
            }
            tag = "font_pack_bar"
        }
        val label = TextView(this).apply {
            text = getString(R.string.qcf_pack_missing, sizeMb)
            textSize = 12f
            setTextColor(palette.text)
            com.gprayer.app.core.Fonts.body(this, this@QuranReaderActivity)
        }
        bar.addView(label, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        val percent = TextView(this).apply {
            text = getString(R.string.qcf_pack_downloading, 0)
            textSize = 12f
            setTextColor(palette.gold)
            typeface = com.gprayer.app.core.Fonts.bold(this@QuranReaderActivity)
            setPadding(dp(8f), 0, 0, 0)
        }
        bar.addView(percent)
        val retry = TextView(this).apply {
            text = getString(R.string.qcf_state_retry)
            textSize = 12f
            setTextColor(palette.gold)
            typeface = com.gprayer.app.core.Fonts.bold(this@QuranReaderActivity)
            setPadding(dp(8f), 0, 0, 0)
            visibility = View.GONE
            isClickable = true
        }
        bar.addView(retry)
        // The page is drawn behind the reader's own top row, so the bar starts below it: the
        // bar's text must never stand on the surah and page title.
        val header = findViewById<View>(R.id.readerTopRow)
        val headerBottom = (header?.bottom ?: 0).coerceAtLeast(dp(48f))
        bar.layoutParams = LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT,
            ViewGroup.LayoutParams.WRAP_CONTENT
        ).apply {
            leftMargin = dp(10f)
            rightMargin = dp(10f)
            topMargin = headerBottom + dp(6f)
            bottomMargin = dp(2f)
        }

        fun begin() {
            retry.visibility = View.GONE
            percent.visibility = View.VISIBLE
            Thread {
                val ok = com.gprayer.app.core.QcfFonts.download(this, pack) { p ->
                    runOnUiThread { percent.text = getString(R.string.qcf_pack_downloading, p) }
                }
                runOnUiThread {
                    if (ok) reloadPage() else {
                        percent.visibility = View.GONE
                        retry.visibility = View.VISIBLE
                    }
                }
            }.start()
        }
        retry.setOnClickListener { begin() }
        // SPEC: it starts by itself. The reader opened a page; the page fetches what it needs.
        bar.post { begin() }
        return bar
    }

    /** The printed page in its own font, with the Unicode layer under it. */
    private fun qcfPage(page: Int): View {
        val view = com.gprayer.app.ui.views.QcfPageView(this)
        view.layoutParams = FrameLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT,
            ViewGroup.LayoutParams.MATCH_PARENT
        )
        view.tag = "qcf_" + page
        // The same ribbon the written page clears, so no line or number is drawn under it.
        view.bottomInsetPx = dp(64f) + if (Prefs.quranShowRecitationBar) dp(60f) else 0
        view.setPage(this, page, palette)
        if (!view.isReady()) return writtenPage(page)
        view.onPageTap = { setChrome(!chromeVisible) }
        view.onAyahClick = { s, a ->
            val state = controller().state
            if (!state.idle) {
                if (s != state.surah) controller().play(s, a, a) else controller().jumpTo(a)
                setChrome(true)
            } else {
                openVerse(s, a)
            }
        }
        view.onAyahLongPress = { s, a -> showAyahMenu(s, a) }
        view.onSelectionChanged = { paintSelectionBar() }
        handler.post {
            try {
                com.gprayer.app.core.QcfFonts.prefetchAround(this, page, 2)
            } catch (e: Exception) {
                // A cache that cannot be filled only means the next page is unpacked later.
            }
        }
        return view
    }

    /** The leaf over the pager: it is the page turn when the reader turns pages. */
    private lateinit var curl: com.gprayer.app.ui.views.PageCurlOverlay

    private fun installCurl() {
        if (::curl.isInitialized) return
        val overlay = com.gprayer.app.ui.views.PageCurlOverlay(this)
        overlay.layoutParams = FrameLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT,
            ViewGroup.LayoutParams.MATCH_PARENT
        )
        overlay.visibility = if (Prefs.quranContinuous) View.GONE else View.VISIBLE
        // The page under the leaf is the page being turned to; the leaf is the one being left.
        overlay.snapshot = { snapshotOfPage() }
        overlay.onPeelStart = { delta ->
            val target = (pager.currentItem + delta).coerceIn(0, pagerCount() - 1)
            if (target != pager.currentItem) pager.setCurrentItem(target, false)
        }
        overlay.onPeelCommit = { }
        overlay.onPeelCancel = { delta ->
            val target = (pager.currentItem - delta).coerceIn(0, pagerCount() - 1)
            pager.setCurrentItem(target, false)
        }
        (findViewById<ViewGroup>(R.id.readerRoot)).addView(overlay)
        curl = overlay
        // The peel reads the drag; the pager keeps its pages where they are.
        if (!Prefs.quranContinuous && ::pager.isInitialized) pager.isUserInputEnabled = false
    }

    /** The page as it is drawn right now, for the leaf to carry. */
    private fun snapshotOfPage(): android.graphics.Bitmap? {
        if (!::pager.isInitialized || pager.width <= 0 || pager.height <= 0) return null
        val child = pager.getChildAt(0) ?: return null
        return try {
            val bitmap = android.graphics.Bitmap.createBitmap(
                pager.width, pager.height, android.graphics.Bitmap.Config.ARGB_8888
            )
            child.draw(android.graphics.Canvas(bitmap))
            bitmap
        } catch (e: Exception) {
            null
        }
    }

    /** The written page: the same page of the mushaf, set in the app's own script font. */
    private fun writtenPage(page: Int): View {
        val view = com.gprayer.app.ui.views.WrittenPageView(this)
        view.layoutParams = FrameLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT,
            ViewGroup.LayoutParams.MATCH_PARENT
        )
        view.tag = "text_$page"
        // The reader's own controls sit over the bottom of the screen; the sheet stops above
        // them so its foot rule and page number are never drawn under the ribbon.
        view.bottomInsetPx = dp(64f) + if (Prefs.quranShowRecitationBar) dp(60f) else 0
        view.setPage(this, page, palette)
        view.onPageTap = { setChrome(!chromeVisible) }
        // SPEC: pinch-to-zoom - two fingers on the page set its size, the same setting the
        // sheet's stepper writes. The page turn is held while the fingers are down, so a zoom
        // is never read as a swipe.
        view.onZoomStart = {
            zoomed = true
            pager.isUserInputEnabled = false
        }
        view.onZoom = { scale ->
            zoomed = false
            lastZoomAt = System.currentTimeMillis()
            pager.isUserInputEnabled = !::curl.isInitialized || curl.visibility != View.VISIBLE
            // The pages are rebuilt after the finger is off the glass, never during the gesture.
            handler.post {
                Prefs.quranTextScale = scale
                reloadPage()
                if (isSheetOpen()) rebuildSheet()
            }
        }
        // SPEC: the page now scrolls inside itself, so the list under it no longer hears the
        // finger: a touch stops the automatic read, and a sideways fling turns the page.
        view.onTouchDown = { stopAutoScroll() }
        view.onPageSwipe = { delta -> if (Prefs.quranContinuous) turnPage(delta) }
        // SPEC: the handle is the second, explicit way back to the tools.
        findViewById<View>(R.id.chromeHandle)?.setOnClickListener { setChrome(true) }
        view.onPageDoubleTap = { markCurrentPage() }
        view.onPageLongPress = { sharePageAsImage(page) }
        // SPEC: the user's decision (19 Dec) - a long press on the verse opens its menu.
        view.onAyahLongPress = { s, a, rule -> showAyahMenu(s, a, rule) }
        // SPEC: a pinch changes the page's own size and keeps it, inside the range the sheet
        // offers - the two write the same setting, so they must stop at the same place.
        view.onPinch = { factor ->
            val next = (Prefs.quranTextScale * factor)
                .coerceIn(Prefs.QURAN_SCALE_MIN, Prefs.QURAN_SCALE_MAX)
            if (kotlin.math.abs(next - Prefs.quranTextScale) > 0.01f) {
                Prefs.quranTextScale = next
                reloadPage()
            }
        }
        view.onAyahClick = { s, a ->
            val state = controller().state
            if (!state.idle) {
                if (s != state.surah) controller().play(s, a, a) else controller().jumpTo(a)
                setChrome(true)
            } else {
                openVerse(s, a)
            }
        }
        // SPEC: the page carries one language only - the reader's. There is no strip under it.
        if (true) return view
        val column = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            layoutParams = FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT
            )
        }
        view.layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f)
        column.addView(view)
        column.addView(translationStrip(page))
        return column
    }

    /** The page's ayat in English, in mushaf order, each with its own number. */
    private fun translationStrip(page: Int): View {
        val scroller = android.widget.ScrollView(this)
        // SPEC: the recitation bar floats over the bottom of the screen, so the strip ends
        // above it. The text stays readable with the bars on screen — no waiting for them
        // to hide.
        scroller.layoutParams = LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT,
            dp(190f)
        ).apply { bottomMargin = dp(132f) }
        scroller.setBackgroundColor(palette.bgDeep)
        scroller.tag = "translation_strip"
        val column = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            tag = "translation_column"
            // The recitation bar floats over the bottom of the page, so the last lines
            // of the translation must clear it.
            setPadding(dp(18f), dp(10f), dp(18f), dp(20f))
        }
        val head = TextView(this)
        val translation = com.gprayer.app.core.TranslationRepository.current(this)
        // SPEC: the header names the translation in the reader's own language - an English or a
        // French reader is not shown an Arabic name - and it takes its direction from the
        // translation it names, once.
        val translationName = if (com.gprayer.app.core.LocaleHelper.tag() == "ar") {
            translation?.nameAr
        } else {
            translation?.nameEn ?: translation?.nameAr
        }
        head.text = getString(R.string.translation_title) + " · " +
            (translationName ?: "") + " · " + com.gprayer.app.core.TranslationRepository.credit(this)
        head.textDirection = if (translation?.isRtl == true) View.TEXT_DIRECTION_RTL else View.TEXT_DIRECTION_LTR
        head.textSize = 11f
        head.setTextColor(palette.muted)
        head.gravity = Gravity.START
        Fonts.body(head, this)
        column.addView(head)

        val range = QuranPages.rangeOf(this, page)
        if (range != null) {
            val (from, to) = range
            var surah = from.first
            while (surah <= to.first) {
                val firstAyah = if (surah == from.first) from.second else 1
                val lastAyah = if (surah == to.first) to.second else QuranMeta.ayahCounts[surah - 1]
                for (ayah in firstAyah..lastAyah) {
                    // SPEC: the words the reader sees are the cleaned ones (forDisplay), never the
                    // stored string, and the reference is a view of its own so the translation is
                    // exactly the translation - nothing prefixed to it.
                    val text = com.gprayer.app.core.TranslationRepository.forDisplay(
                        com.gprayer.app.core.TranslationRepository.ayah(this, surah, ayah)
                    )
                    if (text.isBlank()) continue
                    val reference = TextView(this)
                    // SPEC: the reference is written in the app's own digits - Arabic-Indic in an
                    // Arabic interface - and the line runs the way the translation runs.
                    reference.text = com.gprayer.app.core.Digits.of(surah) + ":" +
                        com.gprayer.app.core.Digits.of(ayah)
                    reference.textSize = 11f
                    reference.setTextColor(palette.gold)
                    reference.gravity = Gravity.START
                    Fonts.body(reference, this)
                    column.addView(reference)
                    val row = TextView(this)
                    row.text = text
                    // SPEC: the translation never drops under 13sp and stays under the Arabic's
                    // own size, so it reads as the translation and not as a second Qur'an.
                    row.textSize = 13.5f
                    row.setTextColor(palette.text)
                    row.textDirection =
                        if (translation?.isRtl == true) View.TEXT_DIRECTION_RTL else View.TEXT_DIRECTION_LTR
                    row.gravity = Gravity.START
                    row.setPadding(0, dp(6f), 0, 0)
                    Fonts.body(row, this)
                    column.addView(row)
                }
                surah++
            }
        }
        scroller.addView(column)
        return scroller
    }

    /**
     * The reader marks its own place: every page turned, and on the way out. The button
     * still exists, but remembering where you stopped no longer depends on pressing it.
     */
    private fun autoMark() {
        val page = currentPage.coerceIn(1, QuranPages.PAGE_COUNT)
        val surah = QuranPages.surahOfPage(this, page)
        val ayah = firstVerseOf(page)?.second ?: 1
        // SPEC: reader v19 — the marks list belongs to the reader, so turning pages only
        // records where they stopped; it never plants a bookmark of its own.
        Prefs.continuePage = page
        Prefs.continueSurah = surah
        Prefs.continueTime = System.currentTimeMillis()
    }

    override fun onPause() {
        autoMark()
        // SPEC: a pinch that was still under the fingers when the screen went away must not leave
        // the page turn locked: the lock is lifted here, not only when the gesture ends.
        zoomed = false
        if (::pager.isInitialized) {
            pager.isUserInputEnabled = !::curl.isInitialized || curl.visibility != View.VISIBLE
        }
        // SPEC: nothing moves behind another app; the strip picks the speed up again on return.
        handler.removeCallbacks(autoTick)
        super.onPause()
    }

    override fun onResume() {
        super.onResume()
        if (autoScrollOn) {
            handler.removeCallbacks(autoTick)
            handler.postDelayed(autoTick, tickMs())
        }
    }

    /** Marks the page on screen, and says so. One button, one meaning. */
    internal fun markCurrentPage() {
        val page = currentPage.coerceIn(1, QuranPages.PAGE_COUNT)
        val surah = QuranPages.surahOfPage(this, page)
        val ayah = firstVerseOf(page)?.second ?: 1
        ReadingHistory.addMark(this, surah, ayah)
        // SPEC: the page itself is saved too, so the marks list can send the reader back to the
        // sheet they were looking at and not only to its first verse.
        ReadingHistory.addPageBookmark(this, page)
        Prefs.continuePage = page
        Prefs.continueSurah = surah
        Prefs.continueTime = System.currentTimeMillis()
        Toast.makeText(this, R.string.bookmark_saved, Toast.LENGTH_SHORT).show()
    }

    /** A verse, wherever it was tapped: remember it, then show its commentary. */
    private var listening: com.gprayer.app.ui.RecitationHighlight? = null

    /** SPEC: the page follows the sound — wired once, after the controller exists. */
    private fun attachListening() {
        if (listening != null) return
        listening = com.gprayer.app.ui.RecitationHighlight(
            findViewById(R.id.readerRoot),
            controller(),
            pageOf = { s, a -> QuranPages.pageOf(this, s, a) },
            currentPage = { currentPage },
            turnTo = { s, a -> goToVerseWithoutClosingTheSheet(s, a) }
        ).also { it.attach() }
    }

    /** The turn the recitation needs: it keeps the tools sheet open, unlike a manual jump. */
    internal fun goToVerseWithoutClosingTheSheet(surahNumber: Int, ayahNumber: Int) {
        currentPage = QuranPages.pageOf(this, surahNumber, ayahNumber).coerceIn(1, QuranPages.PAGE_COUNT)
        verseSurah = surahNumber
        verseAyah = ayahNumber
        // SPEC: listening — in continuous reading the screen follows the sound down the page
        // instead of turning a page the reader cannot see.
        if (Prefs.quranContinuous && ::pageList.isInitialized) {
            val index = (currentPage - 1).coerceIn(0, (QuranPages.PAGE_COUNT - 1).coerceAtLeast(0))
            pageList.scrollToPosition(index)
        }
        pager.setCurrentItem(positionOfPage(currentPage).coerceIn(0, pagerCount() - 1), true)
        updateStatus()
        paintBar()
    }

    private fun openVerse(surahNumber: Int, ayahNumber: Int) {
        verseSurah = surahNumber
        verseAyah = ayahNumber
        paintVerseHighlight(surahNumber, ayahNumber)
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

    /** SPEC: ayah menu — copy one ayah or a range, through the one shared formatter. */
    private fun copyVerse(surahNumber: Int, ayahNumber: Int, toAyah: Int = ayahNumber) {
        val span = com.gprayer.app.core.AyahShare.Span(surahNumber, ayahNumber, toAyah)
        if (com.gprayer.app.core.AyahShare.copy(this, span)) {
            Toast.makeText(this, R.string.copied, Toast.LENGTH_SHORT).show()
        }
    }

    /**
     * SPEC: sharing a page shares the page — the mushaf as it is drawn, with the surah and the
     * page number above it, through the system share sheet.
     */
    private fun sharePageAsImage(page: Int) {
        val target = pageViews().firstOrNull { it.tag == "text_$page" } ?: pageViews().firstOrNull() ?: return
        val density = resources.displayMetrics.density
        // SPEC: the picture is the whole page, not the part of it on the screen, and it is one
        // bitmap from end to end - the band above and the page below are drawn into the same
        // memory. A page too big for the phone is a message, never a crash.
        val bitmap = try {
            target.snapshot(palette, paperColor(), 2f) { canvas, factor, header ->
                val paint = android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG).apply {
                    color = palette.gold
                    textSize = 13 * density * factor
                    textAlign = android.graphics.Paint.Align.CENTER
                }
                val surah = QuranPages.surahOfPage(this, page)
                val label = getString(
                    R.string.share_page_label,
                    QuranMeta.name(surah.coerceIn(1, QuranMeta.SURAH_COUNT)),
                    com.gprayer.app.core.Digits.of(page)
                )
                canvas.drawText(label, canvas.width / 2f, header - 10 * density * factor, paint)
            }
        } catch (e: OutOfMemoryError) {
            null
        } catch (e: RuntimeException) {
            null
        }
        if (bitmap == null) {
            Toast.makeText(this, R.string.reader_share_failed, Toast.LENGTH_SHORT).show()
            return
        }
        ShareCard.shareBitmap(this, bitmap, "page-$page")
        bitmap.recycle()
    }

    private fun shareVerse(
        surahNumber: Int,
        ayahNumber: Int,
        toAyah: Int = ayahNumber,
        withTranslation: Boolean = false
    ) {
        val span = com.gprayer.app.core.AyahShare.Span(surahNumber, ayahNumber, toAyah)
        if (com.gprayer.app.core.AyahShare.shareText(
                this, span, getString(R.string.share_ayah), withTranslation
            )
        ) {
            return
        }
        // Text sharing failed: fall back to the image card that already exists.
        val text = verseText(surahNumber, ayahNumber)
        if (text.isNotBlank()) {
            ShareCard.shareAyah(
                this, palette, QuranMeta.name(surahNumber), ayahNumber, text,
                tafsir = com.gprayer.app.core.TafsirPack.tafsir(this, surahNumber, ayahNumber),
                tafsirSource = getString(R.string.share_tafsir_source)
            )
        }
    }


    private fun panelBackground(): android.graphics.drawable.GradientDrawable {
        val density = resources.displayMetrics.density
        return android.graphics.drawable.GradientDrawable().apply {
            cornerRadius = 18 * density
            setColor(palette.card)
            setStroke((1 * density).toInt(), palette.stroke)
        }
    }

    /**
     * SPEC: the user's decision (19 Dec) - a long press on a verse opens the verse's own menu:
     * copy the Arabic, copy the translation, copy both, or share. The translation rows appear
     * only while a translation is on, so the menu never offers words the reader is not seeing.
     */
    internal fun showAyahMenu(surahNumber: Int, ayahNumber: Int, ruleId: String? = null) {
        val translation = if (Prefs.translationOn || Prefs.translationPrimary) {
            com.gprayer.app.core.TranslationRepository.ayah(this, surahNumber, ayahNumber)
        } else {
            ""
        }
        val labels = ArrayList<String>()
        val actions = ArrayList<() -> Unit>()
        labels.add(getString(R.string.reader_copy_ayah))
        actions.add { copyVerse(surahNumber, ayahNumber) }
        if (translation.isNotBlank()) {
            labels.add(getString(R.string.reader_copy_translation))
            actions.add { copyTranslation(surahNumber, ayahNumber) }
            labels.add(getString(R.string.reader_copy_both))
            actions.add { copyVerseWithTranslation(surahNumber, ayahNumber) }
        }
        // SPEC: the user's request (19 Dec) - free selection, letter by letter, in the page's
        // own text. It is offered here rather than always on, so the swipe, the scroll and the
        // pinch keep the finger until the reader asks for the selection.
        labels.add(getString(R.string.reader_free_select))
        actions.add { beginFreeSelection(surahNumber, ayahNumber) }
        labels.add(getString(R.string.reader_action_share))
        actions.add { shareVerse(surahNumber, ayahNumber, ayahNumber, translation.isNotBlank()) }
        // SPEC: the user's decision (20 Dec) - sharing the verse as text is its own door: the
        // words with the surah's name and the verse's number, and nothing else. It never turns
        // into an image and never adds a translation the reader did not ask for.
        labels.add(getString(R.string.reader_share_ayah_text))
        actions.add {
            val span = com.gprayer.app.core.AyahShare.Span(surahNumber, ayahNumber)
            if (!com.gprayer.app.core.AyahShare.shareText(
                    this, span, getString(R.string.reader_share_ayah_text)
                )
            ) {
                Toast.makeText(this, R.string.error_generic, Toast.LENGTH_SHORT).show()
            }
        }
        // The page picture keeps its own door: a long press now belongs to the verse, so the
        // whole page is shared from this menu instead of from the page's empty margins.
        labels.add(getString(R.string.reader_share_page_image))
        actions.add { sharePageAsImage(currentPage) }

        val title = getString(
            R.string.share_ayah_one,
            QuranMeta.name(surahNumber.coerceIn(1, QuranMeta.SURAH_COUNT)),
            com.gprayer.app.core.Digits.of(ayahNumber)
        )
        val builder = androidx.appcompat.app.AlertDialog.Builder(this).setTitle(title)
        // SPEC: the tajweed pack ships the name and the explanation of all 185 rules and nothing
        // read them. The verse's own menu is where they belong: a tap on the verse already plays
        // it, and a long press is this menu, so the rule is named here instead of taking a gesture
        // of its own. Nothing coloured under the finger means no line at all.
        val rule = ruleId?.let { com.gprayer.app.core.TajweedRules.explain(this, it) }
        if (!rule.isNullOrBlank()) builder.setMessage(rule)
        builder
            .setItems(labels.toTypedArray()) { _, which -> actions.getOrNull(which)?.invoke() }
            .setNegativeButton(R.string.close, null)
            .show()
    }

    /** Turns the visible page into free selection, with the verse the menu was opened on. */
    private fun beginFreeSelection(surahNumber: Int, ayahNumber: Int) {
        // SPEC: the words of a page drawn in its own font are marked word by word, on the same
        // Unicode layer that copy and search read.
        val qcf = qcfPageOnScreen()
        if (qcf != null && qcf.isReady()) {
            qcf.beginSelection(surahNumber, ayahNumber)
            paintSelectionBar()
            return
        }
        val view = pageViews().firstOrNull { it.tag == "text_$currentPage" }
            ?: pageViews().firstOrNull() ?: return
        view.setFreeSelection(true, surahNumber, ayahNumber)
    }

    private fun copyTranslation(surahNumber: Int, ayahNumber: Int) {
        val span = com.gprayer.app.core.AyahShare.Span(surahNumber, ayahNumber)
        if (com.gprayer.app.core.AyahShare.copyTranslation(this, span)) {
            Toast.makeText(this, R.string.copied, Toast.LENGTH_SHORT).show()
        }
    }

    private fun copyVerseWithTranslation(surahNumber: Int, ayahNumber: Int) {
        val span = com.gprayer.app.core.AyahShare.Span(surahNumber, ayahNumber)
        if (com.gprayer.app.core.AyahShare.copyWithTranslation(this, span)) {
            Toast.makeText(this, R.string.copied, Toast.LENGTH_SHORT).show()
        }
    }

    /**
     * SPEC: tapping a verse opens the tafsir sheet — commentary and occasion, one sheet.
     */
    internal fun showAyah(surahNumber: Int, ayahNumber: Int) {
        closeTafsir()
        val overlay = TafsirSheet(
            this,
            palette,
            surahNumber,
            ayahNumber,
            onCopy = { copyVerse(surahNumber, ayahNumber) },
            onShare = { shareVerse(surahNumber, ayahNumber) },
            onMark = { markVerse(surahNumber, ayahNumber) },
            onNote = { editNote(surahNumber, ayahNumber) },
            onListen = {
                closeTafsir()
                controller().play(surahNumber, ayahNumber)
                setChrome(true)
            }
        ).build()
        // SPEC: the sheet goes over the page wherever the reader's own root is; a root that is
        // not there yet must not swallow the sheet silently.
        val host = findViewById<ViewGroup>(R.id.readerRoot)
            ?: (window?.decorView as? ViewGroup)
        host?.addView(overlay)
        tafsirOverlay = overlay
    }

    /** The light wash under the verse whose sheet is open, on whichever page view holds it. */
    internal fun paintVerseHighlight(surahNumber: Int, ayahNumber: Int) {
        val tint = (palette.gold and 0x00FFFFFF) or 0x33000000
        for (view in pageViews()) view.highlightVerse(surahNumber, ayahNumber, tint)
    }

    internal fun clearVerseHighlight() {
        for (view in pageViews()) view.clearHighlight()
    }

    /** The pages drawn in their own QCF font, wherever they sit in the pager or the strip. */
    private fun qcfPageViews(): List<com.gprayer.app.ui.views.QcfPageView> {
        val out = ArrayList<com.gprayer.app.ui.views.QcfPageView>()
        fun walk(view: View) {
            if (view is com.gprayer.app.ui.views.QcfPageView) out.add(view)
            if (view is ViewGroup) for (i in 0 until view.childCount) walk(view.getChildAt(i))
        }
        walk(findViewById(R.id.readerRoot))
        return out
    }

    /** The page on screen, when it is drawn in its own font. */
    private fun qcfPageOnScreen(): com.gprayer.app.ui.views.QcfPageView? =
        qcfPageViews().firstOrNull { it.tag == "qcf_" + currentPage } ?: qcfPageViews().firstOrNull()

    private var selectionBar: View? = null

    /** The copy bar over a page whose words are being marked, and nothing while nothing is. */
    private fun paintSelectionBar() {
        val page = qcfPageOnScreen()
        if (page?.isSelecting() != true) {
            selectionBar?.let { bar -> (bar.parent as? ViewGroup)?.removeView(bar) }
            selectionBar = null
            return
        }
        if (selectionBar != null) return
        val bar = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(6f), dp(4f), dp(6f), dp(4f))
            background = rounded(palette.card, palette.stroke, 16)
        }
        fun chip(label: Int, action: () -> Unit): TextView = TextView(this).apply {
            text = getString(label)
            textSize = 13f
            setTextColor(palette.gold)
            setPadding(dp(12f), dp(8f), dp(12f), dp(8f))
            isClickable = true
            typeface = Fonts.bold(this@QuranReaderActivity)
            setOnClickListener { action() }
        }
        bar.addView(chip(R.string.reader_copy_ayah) {
            val text = page.selectedText()
            if (text.isNotBlank()) {
                val manager = getSystemService(android.content.Context.CLIPBOARD_SERVICE)
                    as? android.content.ClipboardManager
                manager?.setPrimaryClip(android.content.ClipData.newPlainText("quran", text))
                Toast.makeText(this, R.string.copied, Toast.LENGTH_SHORT).show()
            }
            page.endSelection()
            paintSelectionBar()
        })
        bar.addView(chip(R.string.close) {
            page.endSelection()
            paintSelectionBar()
        })
        val params = FrameLayout.LayoutParams(
            ViewGroup.LayoutParams.WRAP_CONTENT,
            ViewGroup.LayoutParams.WRAP_CONTENT
        ).apply {
            gravity = Gravity.BOTTOM or Gravity.CENTER_HORIZONTAL
            bottomMargin = dp(96f)
        }
        (findViewById<ViewGroup>(R.id.readerRoot)).addView(bar, params)
        selectionBar = bar
    }
    private fun pageViews(): List<com.gprayer.app.ui.views.WrittenPageView> {
        val out = ArrayList<com.gprayer.app.ui.views.WrittenPageView>()
        fun walk(view: View) {
            if (view is com.gprayer.app.ui.views.WrittenPageView) out.add(view)
            if (view is ViewGroup) for (i in 0 until view.childCount) walk(view.getChildAt(i))
        }
        walk(findViewById(R.id.readerRoot))
        return out
    }

    internal fun closeTafsir() {
        clearVerseHighlight()
        val overlay = tafsirOverlay ?: return
        (overlay.parent as? ViewGroup)?.removeView(overlay)
        tafsirOverlay = null
    }

    /**
     * SPEC: the note of one verse, kept on this device. Empty text deletes it, so there is no
     * way to leave an invisible note behind.
     */
    internal fun editNote(surahNumber: Int, ayahNumber: Int) {
        val field = android.widget.EditText(this).apply {
            setText(com.gprayer.app.core.AyahNotes.get(this@QuranReaderActivity, surahNumber, ayahNumber).orEmpty())
            hint = getString(R.string.ayah_note_hint)
            setPadding(24, 24, 24, 24)
            minLines = 3
            gravity = android.view.Gravity.TOP or android.view.Gravity.START
        }
        val dialog = androidx.appcompat.app.AlertDialog.Builder(this)
            .setTitle(getString(R.string.ayah_note_title, com.gprayer.app.core.Digits.of(surahNumber), com.gprayer.app.core.Digits.of(ayahNumber)))
            .setView(field)
            .setPositiveButton(R.string.save, null)
            .setNeutralButton(R.string.ayah_note_delete, null)
            .setNegativeButton(R.string.close, null)
            .create()
        dialog.setOnShowListener {
            dialog.getButton(androidx.appcompat.app.AlertDialog.BUTTON_POSITIVE).setOnClickListener {
                com.gprayer.app.core.AyahNotes.set(this, surahNumber, ayahNumber, field.text.toString())
                dialog.dismiss()
                showAyah(surahNumber, ayahNumber)
            }
            dialog.getButton(androidx.appcompat.app.AlertDialog.BUTTON_NEUTRAL).setOnClickListener {
                com.gprayer.app.core.AyahNotes.delete(this, surahNumber, ayahNumber)
                dialog.dismiss()
                showAyah(surahNumber, ayahNumber)
            }
        }
        dialog.show()
    }

    /** One verse bookmarked straight from its sheet. */
    private fun markVerse(surah: Int, ayah: Int) {
        ReadingHistory.addMark(this, surah, ayah)
        Prefs.continuePage = QuranPages.pageOf(this, surah, ayah)
        Prefs.continueSurah = surah
        Prefs.continueTime = System.currentTimeMillis()
        Toast.makeText(this, R.string.bookmark_saved, Toast.LENGTH_SHORT).show()
    }


    // ------------------------------------------------------------------ reader v19

    private fun wireReaderV19() {
        toolbar = findViewById(R.id.readerToolbar)
        recitationBar = findViewById(R.id.recitationBar)
        sheet = findViewById(R.id.toolsSheet)
        sheetScrim = findViewById(R.id.sheetScrim)
        drawer = findViewById(R.id.readerDrawer)
        drawerScrim = findViewById(R.id.drawerScrim)
        drawerItems = findViewById(R.id.drawerItems)
        sheetBody = findViewById(R.id.sheetBody)
        readerSheet = ReaderSheet(this, palette)

        paintToolbar()
        paintRecitationBar()
        buildDrawer()
        drawerScrim.setOnClickListener { closeDrawer() }

        sheetScrim.setOnClickListener { closeSheet() }
        setChrome(false)
    }

    /** The floating strip: a soft gradient over the page with a 1dp rule on top. */
    private fun paintToolbar() {
        val density = resources.displayMetrics.density
        val base = palette.card
        val clear = base and 0x00FFFFFF
        val gradient = android.graphics.drawable.GradientDrawable(
            android.graphics.drawable.GradientDrawable.Orientation.BOTTOM_TOP,
            intArrayOf(withAlpha(base, 0.97f), clear)
        )
        // The 1dp rule on top comes from the shape's own stroke: a separate layer would
        // have no width and would draw a stub in the middle of the bar.
        gradient.setStroke(density.toInt().coerceAtLeast(1), palette.stroke)
        toolbar.background = gradient
        // SPEC: the marks have one door — this bookmark — so it opens the list itself instead of
        // switching to a tab that no longer exists.
        findViewById<ImageButton>(R.id.toolMarks).apply {
            setColorFilter(palette.text)
            setOnClickListener { openSheet(ReaderSheet.TAB_MARKS) }
        }
        // The ribbon's four page actions, in the order of the sheet's own tabs after settings.
        val ids = intArrayOf(R.id.toolTajweed, R.id.toolListen, R.id.toolHifz, R.id.toolKhatma)
        // SPEC: the globe and the gear sit in the top bar, above the page: the translation and
        // the reading settings, both one tap from the text.
        // SPEC: the top bar takes the page's own colour, never a dark scrim on a light page,
        // and its icons take the text colour so the contrast holds in both looks.
        // SPEC: the top bar takes the page's own paper colour, not the card colour - on the
        // cream page a card-coloured bar reads as a white patch stuck to the corner.
        // SPEC: solid paper colour and no outline - a translucent bar with a stroke reads as a
        // white box stuck to the corner of the page.
        val paper = android.graphics.drawable.GradientDrawable().apply {
            setColor(palette.bg)
            cornerRadius = 24f * density
        }
        findViewById<View>(R.id.readerTopBar).apply {
            background = paper
        }
        // SPEC: the user's decision (19 Dec) - the index is one tap from the page itself.
        (findViewById<View>(R.id.readerTopBar) as? android.widget.LinearLayout)?.let { bar ->
            // SPEC: the user's decision (20 Dec) - the drawer is the one door to the reader's
            // other places, so it is the first button of the bar.
            val menu = ImageButton(this).apply {
                setImageResource(R.drawable.ic_reader_menu)
                background = null
                scaleType = android.widget.ImageView.ScaleType.CENTER_INSIDE
                setColorFilter(palette.text)
                contentDescription = getString(R.string.reader_tools_handle)
                setOnClickListener { toggleDrawer() }
            }
            bar.addView(menu, 0, android.widget.LinearLayout.LayoutParams(dp(44f), dp(44f)))
            // SPEC: search is one tap from the page itself, beside the index.
            val search = ImageButton(this).apply {
                setImageResource(R.drawable.ic_set_search)
                background = null
                scaleType = android.widget.ImageView.ScaleType.CENTER_INSIDE
                setColorFilter(palette.text)
                contentDescription = getString(R.string.quran_search_title)
                setOnClickListener {
                    startActivity(
                        android.content.Intent(this@QuranReaderActivity, QuranSearchActivity::class.java)
                    )
                }
            }
            bar.addView(search, android.widget.LinearLayout.LayoutParams(dp(44f), dp(44f)))
            val index = ImageButton(this).apply {
                setImageResource(R.drawable.ic_set_mushaf)
                background = null
                scaleType = android.widget.ImageView.ScaleType.CENTER_INSIDE
                setColorFilter(palette.text)
                contentDescription = getString(R.string.reader_index)
                setOnClickListener {
                    startActivity(android.content.Intent(this@QuranReaderActivity, QuranActivity::class.java))
                }
            }
            bar.addView(index, android.widget.LinearLayout.LayoutParams(dp(44f), dp(44f)))
        }
        findViewById<ImageButton>(R.id.topGlobe).apply {
            setColorFilter(palette.text)
            setOnClickListener { showTranslationPicker() }
        }
        findViewById<ImageButton>(R.id.topSettings).apply {
            setColorFilter(palette.text)
            setOnClickListener { openSheet(ReaderSheet.TAB_SETTINGS) }
        }
        // SPEC: the reader's leading control is the way back out of it - to the library card it
        // was opened from - not a house that jumps to the times screen.
        findViewById<ImageButton>(R.id.toolHome).apply {
            setImageResource(R.drawable.ic_arrow_back)
            contentDescription = getString(R.string.back)
            setColorFilter(palette.text)
            background = paper
            setOnClickListener { finish() }
        }
        ids.forEachIndexed { index, id ->
            findViewById<ImageButton>(id).apply {
                setColorFilter(palette.text)
                setOnClickListener { openSheet(index + ReaderSheet.TAB_TAJWEED) }
            }
        }
    }

    private fun withAlpha(color: Int, alpha: Float): Int {
        val a = (alpha.coerceIn(0f, 1f) * 255).toInt()
        return (color and 0x00FFFFFF) or (a shl 24)
    }

    /** The 60dp bar: play, the verse on screen, the reciter, and the speed. */
    private fun paintRecitationBar() {
        val bar = recitationBar as android.widget.LinearLayout
        val base = palette.card
        bar.background = android.graphics.drawable.GradientDrawable(
            android.graphics.drawable.GradientDrawable.Orientation.BOTTOM_TOP,
            intArrayOf(withAlpha(base, 0.97f), withAlpha(base, 0.55f))
        )
        findViewById<ImageButton>(R.id.barPlay).apply {
            setColorFilter(palette.gold)
            setOnClickListener { toggleRecitation() }
        }
        findViewById<TextView>(R.id.barText).apply {
            setTextColor(palette.text)
        }
        findViewById<TextView>(R.id.barTime).apply {
            setTextColor(palette.muted)
        }
        findViewById<TextView>(R.id.barSpeed).apply {
            setTextColor(palette.gold)
            setOnClickListener { openSheet(ReaderSheet.TAB_LISTEN) }
        }
        paintBar()
    }

    private fun controller(): com.gprayer.app.core.RecitationController {
        recitation?.let { return it }
        val made = com.gprayer.app.core.RecitationController.create(this)
        made.addListener(object : com.gprayer.app.core.RecitationController.Listener {
            override fun onState(state: com.gprayer.app.core.RecitationState) {
                paintBar()
                listenPanel?.let { it.setVerse(state.surah.coerceAtLeast(1), state.ayah.coerceAtLeast(1)) }
            }

            override fun onError(
                error: com.gprayer.app.core.RecitationError,
                surah: Int,
                ayah: Int
            ) {
                Toast.makeText(
                    this@QuranReaderActivity,
                    if (error == com.gprayer.app.core.RecitationError.NOT_DOWNLOADED) {
                        R.string.rec_not_downloaded
                    } else {
                        R.string.rec_playback_failed
                    },
                    Toast.LENGTH_SHORT
                ).show()
                paintBar()
            }
        })
        recitation = made
        return made
    }

    private fun toggleRecitation() {
        val state = controller().state
        if (state.playing) {
            controller().pause()
        } else if (!state.idle) {
            controller().resume()
        } else {
            val (s, a) = currentVerse()
            controller().play(s, a, a)
        }
        paintBar()
    }

    private fun paintBar() {
        if (!::recitationBar.isInitialized) return
        val state = recitation?.state
        val (surahNumber, ayahNumber) = currentVerse()
        val surahName = QuranMeta.name(surahNumber)
        // SPEC: the recitation bar is drawn by one layout, but a screen built before it exists
        // must not crash on a null view - that is a crash on the way into the reader.
        // SPEC: the bar names the verse the reader is standing on, not the first verse of the
        // page: a page 562 sheet used to say «الآية ١» while the page runs 1 to 12.
        val pageRange = if (pageMode) QuranPages.rangeOf(this, currentPage) else null
        val rangeLabel = pageRange?.let { range ->
            val from = range.first
            val to = range.second
            if (from.first == to.first && to.second > from.second) {
                // SPEC (the user's decision, 20 Dec): the juz has no place in the page's own head;
                // it stands in this bar beside the surah and the page's verse range.
                getString(
                    R.string.reader_bar_range_juz,
                    surahName,
                    Digits.of(QuranPages.juzOfPage(this, currentPage)),
                    Digits.of(from.second),
                    Digits.of(to.second)
                )
            } else {
                null
            }
        }
        findViewById<TextView?>(R.id.barText)?.text = rangeLabel ?: getString(
            R.string.reader_bar_verse,
            surahName,
            Digits.of(ayahNumber)
        )
        findViewById<TextView?>(R.id.barTime)?.text = getString(
            R.string.reader_bar_reciter,
            com.gprayer.app.core.QuranAudio.current(this).arabic
        )
        val speed = state?.speed ?: 1f
        // SPEC: design v19 — the badge reads «١×» or «١٫٢٥×», never a percentage.
        findViewById<TextView?>(R.id.barSpeed)?.text = speedLabel(speed)
        findViewById<ImageButton?>(R.id.barPlay)?.setImageResource(
            if (state?.playing == true) R.drawable.ic_reader_pause else R.drawable.ic_reader_listen
        )
    }

    /**
     * SPEC: v20 item 6 — the 2dp line at the bottom shows how far through the mushaf the
     * reader is; it moves with the page, 200ms ease-out.
     */
    private fun paintReadingProgress() {
        val track = findViewById<View>(R.id.readingProgressTrack) ?: return
        val bar = findViewById<View>(R.id.readingProgress) ?: return
        track.post {
            val width = (track.width * (currentPage.toFloat() / QuranPages.PAGE_COUNT)).toInt()
            bar.animate().cancel()
            // SPEC: the bar sits in whichever layout the screen uses. A hard cast to
            // FrameLayout.LayoutParams threw whenever it was a LinearLayout - a crash on entry.
            val params = bar.layoutParams
            if (params is android.widget.FrameLayout.LayoutParams) {
                bar.layoutParams = params.apply { this.width = width.coerceIn(0, track.width) }
            } else if (params is android.widget.LinearLayout.LayoutParams) {
                bar.layoutParams = params.apply { this.width = width.coerceIn(0, track.width) }
            } else {
                bar.layoutParams = params.apply { this.width = width.coerceIn(0, track.width) }
            }
            bar.requestLayout()
            bar.animate().alpha(1f).setDuration(200L).start()
        }
    }

    /** «١×» / «١٫٢٥×» — the decimal separator follows the interface language. */
    private fun speedLabel(speed: Float): String {
        val text = when {
            Math.abs(speed - 1f) < 0.01f -> "1"
            Math.abs(speed - 1.25f) < 0.01f -> "1.25"
            Math.abs(speed - 1.5f) < 0.01f -> "1.5"
            Math.abs(speed - 1.75f) < 0.01f -> "1.75"
            Math.abs(speed - 2f) < 0.01f -> "2"
            else -> String.format(java.util.Locale.US, "%.2f", speed).trimEnd('0').trimEnd('.')
        }
        // Isolated so the multiplication sign stays after the number in a right-to-left line.
        return "\u2066" + com.gprayer.app.core.Digits.of(text) + "×" + "\u2069"
    }

    /**
     * SPEC: the user's decision (20 Dec) - the drawer lists the reader's eight places in one
     * column. Each row is a word, not an icon: a door that names itself is read faster than one
     * that has to be guessed. The row of the open panel carries the copper colour.
     */
    private fun buildDrawer() {
        drawerItems.removeAllViews()
        val ripple = android.util.TypedValue()
        theme.resolveAttribute(android.R.attr.selectableItemBackground, ripple, true)
        DRAWER_LABELS.forEachIndexed { index, label ->
            val row = TextView(this).apply {
                text = getString(label)
                textSize = 15f
                gravity = Gravity.CENTER_VERTICAL
                maxLines = 1
                ellipsize = android.text.TextUtils.TruncateAt.END
                setPadding(dp(20f), 0, dp(20f), 0)
                setTextColor(palette.text)
                typeface = Fonts.regular(this@QuranReaderActivity)
                layoutParams = android.widget.LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, dp(48f)
                )
                isClickable = true
                isFocusable = true
                if (ripple.resourceId != 0) setBackgroundResource(ripple.resourceId)
                setOnClickListener { drawerChose(index) }
            }
            drawerItems.addView(row)
        }
    }

    /** What each row of the drawer does; the sheet tabs are five of the eight. */
    private fun drawerChose(index: Int) {
        closeDrawer()
        when (index) {
            3 -> showTranslationPicker()
            4 -> firstVerseOf(currentPage)?.let { showAyah(it.first, it.second) }
            5 -> startActivity(
                android.content.Intent(this@QuranReaderActivity, QuranActivity::class.java)
            )
            else -> openSheet(DRAWER_TABS[index])
        }
    }

    internal fun toggleDrawer() {
        if (drawerOpen) closeDrawer() else openDrawer()
    }

    /** SPEC: the drawer slides in from the reading edge and the page dims behind it. */
    internal fun openDrawer() {
        if (drawerOpen) return
        stopAutoScroll()
        drawerOpen = true
        paintTabs()
        val width = if (drawer.width > 0) drawer.width.toFloat() else dp(250f).toFloat()
        val off = if (drawer.layoutDirection == View.LAYOUT_DIRECTION_RTL) width else -width
        drawer.visibility = View.VISIBLE
        drawer.translationX = off
        drawer.animate().translationX(0f).setDuration(200L).start()
        drawerScrim.setBackgroundColor(if (palette.night) 0x94000000.toInt() else 0x47000000)
        drawerScrim.alpha = 0f
        drawerScrim.visibility = View.VISIBLE
        drawerScrim.animate().alpha(1f).setDuration(160L).start()
        handler.removeCallbacks(hideChrome)
    }

    internal fun closeDrawer() {
        if (!drawerOpen) return
        drawerOpen = false
        val width = if (drawer.width > 0) drawer.width.toFloat() else dp(250f).toFloat()
        val off = if (drawer.layoutDirection == View.LAYOUT_DIRECTION_RTL) width else -width
        drawer.animate().translationX(off).setDuration(180L)
            .withEndAction { drawer.visibility = View.GONE }.start()
        drawerScrim.animate().alpha(0f).setDuration(140L)
            .withEndAction { drawerScrim.visibility = View.GONE }.start()
        if (chromeVisible) handler.postDelayed(hideChrome, 4000L)
    }

    /** SPEC: design v19 — every tab names itself at the top of the sheet. */
    private fun paintSheetHeader() {
        val titles = intArrayOf(
            R.string.sheet_title_settings, R.string.sheet_title_tajweed,
            R.string.sheet_title_listen, R.string.sheet_title_hifz,
            R.string.sheet_title_khatma, R.string.sheet_title_marks
        )
        val subs = intArrayOf(
            R.string.sheet_sub_settings, R.string.sheet_sub_tajweed,
            R.string.sheet_sub_listen, R.string.sheet_sub_hifz,
            R.string.sheet_sub_khatma, R.string.sheet_sub_marks
        )
        val title = findViewById<TextView>(R.id.sheetTitle)
        val sub = findViewById<TextView>(R.id.sheetSubtitle)
        title.text = getString(titles[sheetTab])
        title.typeface = Fonts.bold(this)
        sub.text = getString(subs[sheetTab])
        sub.typeface = Fonts.regular(this)
        findViewById<View>(R.id.sheetClose).setOnClickListener { closeSheet() }
    }

    private fun paintTabs() {
        paintSheetHeader()
        for (index in 0 until drawerItems.childCount) {
            val row = drawerItems.getChildAt(index) as? TextView ?: continue
            val active = DRAWER_TABS.getOrNull(index) == sheetTab
            row.setTextColor(if (active) palette.gold else palette.text)
            row.typeface = if (active) Fonts.bold(this) else Fonts.regular(this)
        }
    }

    internal fun openSheet(tab: Int) {
        stopAutoScroll()
        sheetTab = if (tab == ReaderSheet.TAB_MARKS) ReaderSheet.TAB_MARKS else tab.coerceIn(0, ReaderSheet.COUNT - 1)

        sheetScrim.setBackgroundColor(if (palette.night) 0x94000000.toInt() else 0x47000000)
        sheetScrim.alpha = 0f
        sheetScrim.visibility = View.VISIBLE
        sheetScrim.animate().alpha(1f).setDuration(120L).start()
        // SPEC: v20 — the sheet rises 200ms; the scrim fades in 120ms behind it.
        sheet.visibility = View.VISIBLE
        rebuildSheet()
        paintTabs()
        sheet.translationY = sheet.height.coerceAtLeast(0).toFloat().takeIf { it > 0f } ?: 200f
        sheet.animate().translationY(0f).setDuration(200L).start()
        handler.removeCallbacks(hideChrome)
    }

    /** Rebuilds the open tab in place, so a setting that changes the page shows at once. */
    internal fun rebuildSheet() {
        if (sheet.visibility != View.VISIBLE) return
        sheetBody.removeAllViews()
        val view = readerSheet?.build(sheetTab) ?: return
        sheetBody.addView(view)
        paintTabs()
    }

    private fun showTab(index: Int) {
        sheetTab = index
        rebuildSheet()
    }

    private fun closeSheet() {
        sheet.visibility = View.GONE
        sheetScrim.visibility = View.GONE
        if (chromeVisible) handler.postDelayed(hideChrome, 4000L)
    }

    internal fun isSheetOpen(): Boolean = ::sheet.isInitialized && sheet.visibility == View.VISIBLE

    /** The verse the reader is looking at: the tapped one, or the page's first verse. */
    /** The page on screen, for the marks panel. */
    internal fun currentPageNumber(): Int = currentPage.coerceIn(1, QuranPages.PAGE_COUNT)

    internal fun currentVerse(): Pair<Int, Int> {
        val page = currentPage.coerceIn(1, QuranPages.PAGE_COUNT)
        if (pageMode) {
            val first = firstVerseOf(page)
            if (first != null) return first
        }
        return verseSurah.coerceAtLeast(1) to verseAyah.coerceAtLeast(1)
    }

    /** SPEC: a saved page opens the way any page does - the sheet closes and the page arrives. */
    internal fun goToPage(page: Int) {
        closeSheet()
        currentPage = page.coerceIn(1, QuranPages.PAGE_COUNT)
        firstVerseOf(currentPage)?.let {
            verseSurah = it.first
            verseAyah = it.second
        }
        if (Prefs.quranContinuous && ::pageList.isInitialized) {
            pageList.scrollToPosition((currentPage - 1).coerceIn(0, QuranPages.PAGE_COUNT - 1))
        } else if (::pager.isInitialized) {
            pager.setCurrentItem(positionOfPage(currentPage).coerceIn(0, pagerCount() - 1), true)
        }
        updateStatus()
        paintBar()
    }

    internal fun goToVerse(surahNumber: Int, ayahNumber: Int) {
        closeSheet()
        val target = QuranPages.pageOf(this, surahNumber, ayahNumber)
        currentPage = target.coerceIn(1, QuranPages.PAGE_COUNT)
        verseSurah = surahNumber
        verseAyah = ayahNumber
        pager.setCurrentItem(positionOfPage(currentPage).coerceIn(0, pagerCount() - 1), true)
        updateStatus()
        paintBar()
    }

    /**
     * SPEC: the user's decision (20 Dec) - one list, every language, with its translator and its
     * licence. The three ways to read sit at the top of it, and they are the same three the
     * reader's settings show.
     *
     * A language whose pack is on the phone is chosen with a tap. A language whose pack is not is
     * downloaded in its own row, with its size and then its progress: nothing on the page waits
     * for it, the Arabic keeps reading while the bytes come, and the pack is applied the moment it
     * lands. A download that fails leaves the reader on Arabic and offers itself again in the same
     * row - no dialog says a word about it.
     */
    internal fun showTranslationPicker() {
        val all = com.gprayer.app.core.TranslationRepository.index(this)
        val packs = HashMap<String, com.gprayer.app.core.ContentPack?>()
        for (info in all) {
            packs[info.code] = com.gprayer.app.core.ContentPacks.quranTranslation(this, info.code)
        }
        val progress = HashMap<String, Int>()
        val running = HashSet<String>()
        val failed = HashSet<String>()
        val names = HashMap<String, TextView>()
        val actions = HashMap<String, TextView>()
        val bars = HashMap<String, android.widget.ProgressBar>()

        val dialog = android.app.Dialog(this)
        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(16f), dp(14f), dp(16f), dp(14f))
            background = rounded(palette.card, palette.stroke, 18)
        }
        root.addView(TextView(this).apply {
            text = getString(R.string.sheet_setting_translation)
            textSize = 16f
            setTextColor(palette.text)
            typeface = Fonts.bold(this@QuranReaderActivity)
            setPadding(dp(2f), 0, dp(2f), dp(10f))
        })

        // The three ways to read, the same three the settings row carries.
        val segments = ArrayList<TextView>()
        val segmented = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            setPadding(dp(4f), dp(4f), dp(4f), dp(4f))
            background = rounded(palette.bgDeep, palette.bgDeep, 14)
        }
        val modeLabels = com.gprayer.app.core.TranslationMode.labels(this)
        var paintMode: () -> Unit = {}
        for (i in modeLabels.indices) {
            val cell = TextView(this).apply {
                text = modeLabels[i]
                textSize = 14f
                gravity = Gravity.CENTER
                Fonts.body(this, this@QuranReaderActivity)
                layoutParams = LinearLayout.LayoutParams(0, dp(38f), 1f)
                isClickable = true
                setOnClickListener {
                    com.gprayer.app.core.TranslationMode.set(this@QuranReaderActivity, i)
                    paintMode()
                    reloadPage()
                    if (isSheetOpen()) rebuildSheet()
                }
            }
            segments.add(cell)
            segmented.addView(cell)
        }
        root.addView(segmented)
        root.addView(View(this).apply { layoutParams = LinearLayout.LayoutParams(1, dp(10f)) })

        var choose: (String) -> Unit = {}
        var start: (String, com.gprayer.app.core.ContentPack) -> Unit = { _, _ -> }
        var render: (String) -> Unit = {}

        val listColumn = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        for (info in all) {
            val texts = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
            val name = TextView(this).apply {
                text = info.nameAr
                textSize = 15f
                setTextColor(palette.text)
                Fonts.body(this, this@QuranReaderActivity)
            }
            val credit = TextView(this).apply {
                text = listOf(info.translator, info.licenceName)
                    .filter { it.isNotBlank() }
                    .joinToString(" · ")
                textSize = 12f
                setTextColor(palette.muted)
                Fonts.body(this, this@QuranReaderActivity)
            }
            texts.addView(name)
            texts.addView(credit)
            val bar = android.widget.ProgressBar(this, null, android.R.attr.progressBarStyleHorizontal).apply {
                max = 100
                visibility = View.GONE
                layoutParams = LinearLayout.LayoutParams(dp(58f), dp(6f))
            }
            val action = TextView(this).apply {
                textSize = 13f
                setTextColor(palette.gold)
                gravity = Gravity.END
                setPadding(dp(8f), 0, 0, 0)
                Fonts.body(this, this@QuranReaderActivity)
            }
            val row = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                minimumHeight = dp(54f)
                setPadding(dp(10f), dp(8f), dp(10f), dp(8f))
                addView(texts, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
                addView(bar)
                addView(action)
                setOnClickListener {
                    val pack = packs[info.code]
                    val downloaded = pack != null &&
                        com.gprayer.app.core.ContentPacks.isDownloaded(this@QuranReaderActivity, pack)
                    when {
                        info.bundled || downloaded -> choose(info.code)
                        pack != null && !running.contains(info.code) -> start(info.code, pack)
                    }
                }
            }
            names[info.code] = name
            actions[info.code] = action
            bars[info.code] = bar
            // The row answers to its language's code, so the list can be driven by a test the
            // same way a finger drives it.
            row.tag = "lang_" + info.code
            listColumn.addView(row)
        }

        paintMode = {
            val mode = com.gprayer.app.core.TranslationMode.of(this)
            for (i in segments.indices) {
                val chosen = i == mode
                segments[i].setTextColor(if (chosen) palette.bg else palette.muted)
                segments[i].background = if (chosen) rounded(palette.gold, palette.gold, 11) else null
            }
        }

        choose = { code ->
            if (com.gprayer.app.core.TranslationRepository.select(this, code)) {
                // SPEC: the user asked for that language by tapping it. If the page was reading
                // Arabic alone it now reads both; a page already showing a translation keeps the
                // way it was reading.
                if (com.gprayer.app.core.TranslationMode.of(this) == com.gprayer.app.core.TranslationMode.ARABIC) {
                    com.gprayer.app.core.TranslationMode.set(this, com.gprayer.app.core.TranslationMode.BOTH)
                }
                reloadPage()
                if (isSheetOpen()) rebuildSheet()
                for (info in all) render(info.code)
            }
        }

        start = { code, pack ->
            running.add(code)
            failed.remove(code)
            progress[code] = -1
            render(code)
            Thread({
                val ok = com.gprayer.app.core.ContentPacks.download(this, pack) { bytes ->
                    val pct = if (pack.bytes > 0) {
                        ((bytes * 100) / pack.bytes).toInt().coerceIn(0, 100)
                    } else {
                        -1
                    }
                    runOnUiThread {
                        if (dialog.isShowing) {
                            progress[code] = pct
                            render(code)
                        }
                    }
                }
                runOnUiThread {
                    running.remove(code)
                    progress.remove(code)
                    if (ok) {
                        choose(code)
                    } else {
                        // SPEC: a failed download leaves the reader on the Arabic page and offers
                        // itself again in its own row. No dialog, no lost page.
                        failed.add(code)
                    }
                    if (dialog.isShowing) render(code)
                }
            }, "translation-pack").start()
        }

        render = { code ->
            val info = all.firstOrNull { it.code == code }
            val name = names[code]
            val action = actions[code]
            val bar = bars[code]
            if (info != null && name != null && action != null && bar != null) {
                val pack = packs[code]
                val downloaded = pack != null &&
                    com.gprayer.app.core.ContentPacks.isDownloaded(this, pack)
                val available = info.bundled || downloaded
                val selected = available &&
                    com.gprayer.app.core.TranslationRepository.current(this)?.code == code
                name.setTextColor(if (available) palette.text else palette.muted)
                bar.visibility = View.GONE
                when {
                    running.contains(code) -> {
                        val pct = progress[code] ?: -1
                        action.text = if (pct >= 0) "$pct%" else ""
                        action.setTextColor(palette.gold)
                        bar.visibility = View.VISIBLE
                        bar.progress = pct.coerceAtLeast(0)
                    }
                    failed.contains(code) -> {
                        action.text = getString(R.string.radio_retry)
                        action.setTextColor(palette.gold)
                    }
                    selected -> {
                        action.text = "✓"
                        action.setTextColor(palette.gold)
                    }
                    available -> {
                        action.text = ""
                    }
                    pack != null -> {
                        action.text = getString(
                            R.string.translation_download_size,
                            (pack.bytes / 1024L).toInt()
                        )
                        action.setTextColor(palette.gold)
                    }
                    else -> {
                        action.text = getString(R.string.downloads_unavailable)
                        action.setTextColor(palette.muted)
                    }
                }
            }
        }

        val scroll = android.widget.ScrollView(this).apply { isFillViewport = false }
        scroll.addView(listColumn)
        root.addView(scroll, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f))
        dialog.setContentView(root)
        dialog.window?.setBackgroundDrawable(
            android.graphics.drawable.ColorDrawable(android.graphics.Color.TRANSPARENT)
        )
        val metrics = resources.displayMetrics
        dialog.window?.setLayout((metrics.widthPixels * 0.92f).toInt(), (metrics.heightPixels * 0.8f).toInt())
        // Closing the list is not a choice: the page keeps reading the way it was.
        dialog.setOnDismissListener { if (isSheetOpen()) rebuildSheet() }
        paintMode()
        for (info in all) render(info.code)
        dialog.show()
    }

    /** A rounded fill for the picker's own card and its segments. */
    private fun rounded(fill: Int, stroke: Int, radiusDp: Int): android.graphics.drawable.GradientDrawable =
        android.graphics.drawable.GradientDrawable().apply {
            cornerRadius = dp(radiusDp.toFloat()).toFloat()
            setColor(fill)
            setStroke(dp(1f), stroke)
        }

    /** The whole recitation panel, shown inside the listen tab; one controller behind both. */
    /**
     * SPEC: the sheet gets its own recitation bar, built fresh every time. Handing the reader's
     * own bar to the sheet (and back) is what threw "child already has a parent" inside the tap
     * handler, which killed the screen and dropped the reader on the surah index.
     */
    internal fun freshRecitationPanel(): View {
        val panel = com.gprayer.app.ui.RecitationBarView(this)
        panel.layoutParams = android.widget.LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT,
            ViewGroup.LayoutParams.WRAP_CONTENT
        )
        val (surahNumber, ayahNumber) = currentVerse()
        panel.bind(controller())
        panel.setVerse(surahNumber, ayahNumber)
        return panel
    }

    internal fun recitationPanel(): View {
        listenPanel?.let { return it }
        val panel = com.gprayer.app.ui.RecitationBarView(this)
        panel.layoutParams = android.widget.LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT,
            ViewGroup.LayoutParams.WRAP_CONTENT
        )
        val (surahNumber, ayahNumber) = currentVerse()
        panel.bind(controller())
        panel.setVerse(surahNumber, ayahNumber)
        listenPanel = panel
        return panel
    }

    /** One page forward (+1) or back (-1), in whichever reading mode is on. */
    private fun turnPage(delta: Int) {
        val target = (currentPage + delta).coerceIn(1, QuranPages.PAGE_COUNT)
        if (target == currentPage) return
        if (Prefs.quranContinuous) {
            currentPage = target
            Prefs.quranLastPage = target
            pageList.smoothScrollToPosition((target - 1).coerceIn(0, QuranPages.PAGE_COUNT - 1))
        } else {
            pager.setCurrentItem(positionOfPage(target).coerceIn(0, pagerCount() - 1), true)
        }
    }

    /** How long between steps: level 10 is fast, level 1 is a slow read. */
    private fun intervalMs(): Long = (7000L - (Prefs.quranAutoScroll - 1) * 700L).coerceAtLeast(700L)

    internal fun isAutoScrolling(): Boolean = autoScrollOn

    internal fun toggleAutoScroll() {
        autoScrollOn = !autoScrollOn
        handler.removeCallbacks(autoTick)
        autoCarry = 0f
        if (autoScrollOn) handler.postDelayed(autoTick, tickMs())
    }

    /** A touch is the reader taking over: the automatic scroll stops at once. */
    /** Stops the sound where it is: used before the reader, or the surah, changes under it. */
    internal fun stopRecitation() {
        try {
            controller().stop()
        } catch (e: Exception) {
            // Nothing was playing; stopping twice is not an error worth a screen.
        }
        listening?.refresh()
    }

    /** The speed changed while the text is moving: the next step is timed from now. */
    internal fun setAutoScrollSpeed(level: Int) {
        Prefs.quranAutoScroll = level.coerceIn(1, 10)
        if (!autoScrollOn) return
        handler.removeCallbacks(autoTick)
        autoCarry = 0f
        handler.postDelayed(autoTick, tickMs())
    }

    internal fun stopAutoScroll() {
        if (!autoScrollOn) return
        autoScrollOn = false
        handler.removeCallbacks(autoTick)
    }

    private fun step() {
        if (Prefs.quranContinuous) {
            // Level 1 is a slow read, level 10 is a quick one: about 14 to 140 pixels a second,
            // spent in whole pixels so a slow level still moves.
            val perSecond = 14f + (Prefs.quranAutoScroll - 1) * 14f
            autoCarry += perSecond * 0.033f
            val whole = autoCarry.toInt()
            if (whole > 0) {
                autoCarry -= whole
                pageList.scrollBy(0, whole)
            }
        } else {
            val next = currentPage + 1
            if (next in 1..QuranPages.PAGE_COUNT) {
                pager.setCurrentItem(positionOfPage(next).coerceIn(0, pagerCount() - 1), true)
            } else {
                stopAutoScroll()
            }
        }
    }

    /** SPEC: reader v19 — continuous scroll or page turning, and the place survives the switch. */
    private fun applyReadingMode() {
        val continuous = Prefs.quranContinuous
        if (::curl.isInitialized) {
            // SPEC: turning a page is the leaf being lifted, so the peel takes the drag and the
            // pager keeps its own pages still.
            curl.visibility = if (continuous) View.GONE else View.VISIBLE
            if (::pager.isInitialized) pager.isUserInputEnabled = false
        }
        pageList.visibility = if (continuous) View.VISIBLE else View.GONE
        pager.visibility = if (continuous) View.GONE else View.VISIBLE
        if (continuous) {
            (pageList.adapter as? ContinuousAdapter)?.notifyDataSetChanged()
            pageList.scrollToPosition((currentPage - 1).coerceIn(0, QuranPages.PAGE_COUNT - 1))
        }
    }

    /** The same written page, stacked down the screen instead of turned sideways. */
    private inner class ContinuousAdapter : RecyclerView.Adapter<PageHolder>() {
        override fun getItemCount(): Int = QuranPages.PAGE_COUNT

        override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): PageHolder {
            val frame = FrameLayout(this@QuranReaderActivity)
            frame.layoutParams = RecyclerView.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                (resources.displayMetrics.heightPixels * 0.92f).toInt()
            )
            return PageHolder(frame)
        }

        override fun onBindViewHolder(holder: PageHolder, position: Int) {
            val frame = holder.frame
            frame.removeAllViews()
            // SPEC: the strip carries the same page the pager does - the printed image when it is
            // on the phone, the written page when it is not.
            frame.addView(pageView(position + 1))
            frame.tag = "cont_${position + 1}"
        }
    }

    /** SPEC: a surah downloads in the background; the tab shows the state when it lands. */
    internal fun downloadSurah(code: String, surah: Int) {
        // SPEC: the same Wi-Fi rule as the downloads screen; here a line, not a dialog.
        if (!com.gprayer.app.core.AudioLibrary.mayDownload(this)) {
            Toast.makeText(this, R.string.downloads_wifi_only_note, Toast.LENGTH_LONG).show()
            return
        }
        Toast.makeText(this, R.string.listen_downloading, Toast.LENGTH_SHORT).show()
        Thread {
            val ok = com.gprayer.app.core.AudioLibrary.downloadSurah(this, code, surah)
            runOnUiThread {
                Toast.makeText(
                    this,
                    if (ok) R.string.listen_download_done else R.string.listen_download_failed,
                    Toast.LENGTH_SHORT
                ).show()
                rebuildSheet()
            }
        }.start()
    }

    /** Rebuilds the page after a setting changed: same place, new look. */
    internal fun reloadPage() {
        // The spread can come or go with a settings change or a turn of the device.
        applySpread()
        applyReadingMode()
        pager.adapter = PagesAdapter()
        pager.setCurrentItem(positionOfPage(currentPage).coerceIn(0, pagerCount() - 1), false)
        updateStatus()
        listening?.refresh()
    }

    /**
     * SPEC: two facing pages — the activity survives a rotation, so the pairing is worked out
     * again here; a phone turned sideways opens the spread, and turned back closes it.
     */
    override fun onConfigurationChanged(newConfig: Configuration) {
        super.onConfigurationChanged(newConfig)
        val was = twoPage
        applySpread()
        if (was != twoPage) {
            applyReadingMode()
            pager.adapter = PagesAdapter()
            pager.setCurrentItem(positionOfPage(currentPage).coerceIn(0, pagerCount() - 1), false)
            updateStatus()
        }
    }

    override fun onDestroy() {
        handler.removeCallbacks(hideChrome)
        // SPEC: a screen that is gone must not keep listening or playing. The highlight is a
        // listener on the one controller, so leaving it attached kept the whole page alive.
        listening?.detach()
        listening = null
        recitation?.pause()
        super.onDestroy()
    }
}
