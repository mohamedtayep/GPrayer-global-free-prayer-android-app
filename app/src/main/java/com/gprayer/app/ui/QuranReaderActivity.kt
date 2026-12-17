package com.gprayer.app.ui

import android.content.Intent
import android.content.res.Configuration
import android.os.Bundle
import android.os.Handler
import android.os.Looper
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

        verseSurah = surah
        verseAyah = startAyah
        currentAyah = startAyah

        status = findViewById(R.id.readerStatus)
        Fonts.body(status, this, true)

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
                autoMark()
            }
        })

        wireBack()
        wireChrome()

        // One reader, one pagination: the 604 pages of the mushaf, whether the page is
        // shown as artwork or set in the app font.
        pageMode = QuranPages.available(this)
        currentPage = Prefs.quranLastPage.coerceIn(1, QuranPages.PAGE_COUNT)
        if (startPage > 0) {
            currentPage = startPage.coerceIn(1, QuranPages.PAGE_COUNT)
        } else {
            currentPage = QuranPages.pageOf(this, surah, startAyah)
        }
        showPager(false)
        setChrome(false)
        offerContinue(intent.hasExtra(EXTRA_PAGE) || intent.hasExtra(EXTRA_AYAH))
        recordReading()
    }

    /** The two strips: the index and where you are on top, the verse actions below. */
    /** Back leaves the page for the Quran, not the whole app. */
    private fun wireBack() {
        onBackPressedDispatcher.addCallback(this, object : androidx.activity.OnBackPressedCallback(true) {
            override fun handleOnBackPressed() {
                if (isTaskRoot) {
                    startActivity(Intent(this@QuranReaderActivity, QuranActivity::class.java))
                }
                finish()
            }
        })
    }

    private fun wireChrome() {
        // Both standing buttons sit on a light, see-through chip so the page reads through.
        val density = resources.displayMetrics.density
        val glass = android.graphics.drawable.GradientDrawable().apply {
            cornerRadius = 100f * density
            setColor(if (palette.night) 0x99000000.toInt() else 0x99FFFFFF.toInt())
            setStroke((1 * density).toInt(), if (palette.night) 0x40FFFFFF else 0x33000000)
        }
        findViewById<View>(R.id.readerHome).background = glass
        findViewById<View>(R.id.readerMode).background = glass
        findViewById<ImageButton>(R.id.readerHome).apply {
            setColorFilter(palette.gold)
            setOnClickListener {
                startActivity(
                    Intent(this@QuranReaderActivity, MainActivity::class.java)
                        .addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP)
                )
            }
        }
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
        findViewById<TextView>(R.id.actContinue).apply {
            setTextColor(palette.text)
            Fonts.body(this, this@QuranReaderActivity)
            setOnClickListener { markCurrentPage() }
        }
    }

    /** Show both strips for a moment, then let them fade back out of the page. */
    internal fun setChrome(show: Boolean) {
        chromeVisible = show
        // The printed sheet carries its own frame, surah band and page number, so nothing
        // is drawn above it. Only the verse actions appear, and only when asked for.
        findViewById<View>(R.id.readerTopBar).visibility = View.GONE
        findViewById<View>(R.id.readerBottomBar).visibility = if (show) View.VISIBLE else View.GONE
        // The way out and the text/artwork switch stay on the page at all times: nobody
        // should have to guess that tapping the page brings them back.
        paintModeButton()
        paintActionLabels()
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

    /** The 604 pages in a pager: the page follows the finger and settles on its own. */
    private fun showPager(animate: Boolean) {
        pageMode = true
        Prefs.quranPageMode = true
        twoPage = Prefs.quranTwoPage && isLandscape()
        pager.visibility = View.VISIBLE
        zoomed = false
        pager.isUserInputEnabled = true
        pager.adapter = PagesAdapter()
        pager.setCurrentItem(positionOfPage(currentPage).coerceIn(0, pagerCount() - 1), animate)
        pager.setBackgroundColor(paperColor())
        updateStatus()
    }

    /** Text or images, one tap away and remembered. */
    private fun paintModeButton() {
        val mode = findViewById<TextView>(R.id.readerMode) ?: return
        mode.text = getString(if (Prefs.mushafImages) R.string.reader_mode_text else R.string.reader_mode_images)
        mode.setTextColor(palette.gold)
        mode.typeface = Fonts.bold(this)
        mode.setOnClickListener {
            toggleArtwork()
            paintModeButton()
            Toast.makeText(
                this,
                if (Prefs.mushafImages) R.string.reader_mode_now_images else R.string.reader_mode_now_text,
                Toast.LENGTH_SHORT
            ).show()
        }
    }

    /** The sheet's own paper colour, so the screen and the page read as one piece. */
    private fun paperColor(): Int = if (palette.night) 0xFF14110E.toInt() else 0xFFF7F1E4.toInt()

    private fun paintActionLabels() {
        val copy = findViewById<TextView>(R.id.actCopy) ?: return
        val share = findViewById<TextView>(R.id.actShare) ?: return
        if (Prefs.mushafImages) {
            copy.text = getString(R.string.reader_copy_first)
            share.text = getString(R.string.reader_share_first)
        } else {
            copy.text = getString(R.string.reader_action_copy)
            share.text = getString(R.string.reader_action_share)
        }
    }

    private fun toggleArtwork() {
        Prefs.mushafImages = !Prefs.mushafImages
        paintActionLabels()
        // Same page, other setting: the adapter re-binds the page on screen.
        pager.adapter = PagesAdapter()
        pager.setCurrentItem(positionOfPage(currentPage).coerceIn(0, pagerCount() - 1), false)
        updateStatus()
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

    /** One page of the mushaf: the published artwork, or the same verses set in the app font. */
    private fun pageView(page: Int): View {
        if (!Prefs.mushafImages) return writtenPage(page)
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

    /** The written page: the same page of the mushaf, set in the app's own script font. */
    private fun writtenPage(page: Int): View {
        val view = com.gprayer.app.ui.views.WrittenPageView(this)
        view.layoutParams = FrameLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT,
            ViewGroup.LayoutParams.MATCH_PARENT
        )
        view.tag = "text_$page"
        view.setPage(this, page, palette)
        view.onPageTap = { setChrome(!chromeVisible) }
        view.onPageDoubleTap = { markCurrentPage() }
        view.onAyahClick = { s, a -> openVerse(s, a) }
        return view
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
        super.onPause()
    }

    /** Marks the page on screen, and says so. One button, one meaning. */
    internal fun markCurrentPage() {
        val page = currentPage.coerceIn(1, QuranPages.PAGE_COUNT)
        val surah = QuranPages.surahOfPage(this, page)
        val ayah = firstVerseOf(page)?.second ?: 1
        ReadingHistory.addMark(this, surah, ayah)
        Prefs.continuePage = page
        Prefs.continueSurah = surah
        Prefs.continueTime = System.currentTimeMillis()
        Toast.makeText(this, R.string.bookmark_saved, Toast.LENGTH_SHORT).show()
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

    /** SPEC: ayah menu — copy one ayah or a range, through the one shared formatter. */
    private fun copyVerse(surahNumber: Int, ayahNumber: Int, toAyah: Int = ayahNumber) {
        val span = com.gprayer.app.core.AyahShare.Span(surahNumber, ayahNumber, toAyah)
        if (com.gprayer.app.core.AyahShare.copy(this, span)) {
            Toast.makeText(this, R.string.copied, Toast.LENGTH_SHORT).show()
        }
    }

    private fun shareVerse(surahNumber: Int, ayahNumber: Int, toAyah: Int = ayahNumber) {
        val span = com.gprayer.app.core.AyahShare.Span(surahNumber, ayahNumber, toAyah)
        if (com.gprayer.app.core.AyahShare.shareText(this, span, getString(R.string.share_ayah))) {
            return
        }
        // Text sharing failed: fall back to the image card that already exists.
        val text = verseText(surahNumber, ayahNumber)
        if (text.isNotBlank()) {
            ShareCard.shareAyah(this, palette, QuranMeta.names[surahNumber - 1], ayahNumber, text)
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

    /** A verse sheet: the text, and what can be done with it. */
    internal fun showAyah(surahNumber: Int, ayahNumber: Int) {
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
            .setNegativeButton(R.string.mark_verse) { _, _ -> markVerse(surahNumber, ayahNumber) }
            .create()
        dialog.show()
        dialog.window?.setBackgroundDrawable(panelBackground())
    }

    /** One verse bookmarked straight from its sheet. */
    private fun markVerse(surah: Int, ayah: Int) {
        ReadingHistory.addMark(this, surah, ayah)
        Prefs.continuePage = QuranPages.pageOf(this, surah, ayah)
        Prefs.continueSurah = surah
        Prefs.continueTime = System.currentTimeMillis()
        Toast.makeText(this, R.string.bookmark_saved, Toast.LENGTH_SHORT).show()
    }

    override fun onDestroy() {
        handler.removeCallbacks(hideChrome)
        super.onDestroy()
    }
}
