package com.gprayer.app.ui

import android.graphics.drawable.GradientDrawable
import androidx.core.content.ContextCompat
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
class QuranReaderActivity : BaseActivity(), BottomNav.Tabbed {

    override val handlesTopInset: Boolean get() = true

    /** الشاشة بتعلن تابها بنفسها؛ البار بيقرأ منها مش بيحسبه */
    override val tab = BottomNav.QURAN


    /** The page carries the home button instead of an arrow. */
    override val showsBackArrow: Boolean = false


    companion object {
        const val EXTRA_SURAH = "surah"
        const val EXTRA_AYAH = "ayah"
        const val EXTRA_PAGE = "page"

        /** بند ١٨ (3.0.0): سطر الإعدادات بيفتح نفس درج القارئ. */
        const val EXTRA_OPEN_PANEL = "open_panel"

        /** Opened as the app's home screen: the pill carries navigation. */
        const val EXTRA_HOME = "reader_home"
        const val EXTRA_FROM_PAGE = "from_page"
    }

    private lateinit var palette: Palette
    /** نفس بالونة قارئ الصور بالحرف: شريط أفقي ١٩٠dp، صفين × ٥، بدون كارت جوه. */
    private var verseBalloon: com.gprayer.app.ui.AyahBalloon? = null
    private lateinit var pager: ViewPager2
    private lateinit var pageList: androidx.core.widget.NestedScrollView
    private lateinit var topBar: View
    private lateinit var topTitle: TextView

    // الشريط السفلي: مدخل الدرج + السورة + الجزء + الصفحة، نفس ترتيب وضع الصور
    private var bottomBand: View? = null
    private var bandSurah: TextView? = null
    private var bandJuz: TextView? = null
    private var bandPage: TextView? = null

    private var pageMode = false

    /** How many pages the continuous sheet keeps below the reader. */
    private val CONTINUOUS_WINDOW = 24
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
    private var barTicker: Runnable? = null
    private val hideChrome = Runnable { setChrome(false) }

    // SPEC: reader v19 — the floating toolbar, the recitation bar and the one tools sheet.
    private lateinit var toolbar: View
    private lateinit var recitationBar: View
    private var recitation: com.gprayer.app.core.RecitationController? = null
    private var tafsirOverlay: View? = null
    private var autoScrollOn = false

    /** آخر قارئ اتقال للمستخدم إن تظليله مش متاح — الرسالة مرة واحدة لكل قارئ. */
    private var noTimingNoticed: String? = null

    /** SPEC: reader v19 — auto-scroll, levels 1 (slowest) to 10 (fastest). */
    private val TICK_MS = 50L

    /** آخر مرة اتقلبت فيها صفحة في وضع الصفحات — التقليب بمدة الصفحة مش بكل نبضة. */
    private var lastPageTurnAt = 0L

    private val autoTick = object : Runnable {
        override fun run() {
            if (!autoScrollOn) return
            // قرار محمد (٢٨ ديسمبر، اقتراح ٥): والصوت شغال، التمرير يمشي مع التلاوة — الصفحة
            // بتتحرك من الآية اللي بتتلا مش من مؤقت. قبل كده كان بيقفل التمرير خالص، فالمستخدم
            // كان لازم يشغّله تاني بعد ما الصوت يقف. دلوقتي المؤقت بيستنى (من غير ما يتحرك)
            // ويرجع لسرعته المختارة أول ما الصوت يقف.
            if (recitation?.state?.playing == true) {
                handler.postDelayed(this, intervalMs())
                return
            }
            step()
            handler.postDelayed(this, intervalMs())
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        // قرار محمد (٢٩ ديسمبر): ربط الترجمة بلغة الواجهة **قبل** رسم أي صفحة. قبل كده
        // كان بيتنادى في MawaqitiApp على thread خلفي بعد warming كتير، فالصفحة كانت
        // بتترسم عربي والفلاج يتظبط بعدين من غير أي إعادة رسم.
        runCatching { com.gprayer.app.core.TranslationRepository.ensureLanguageTranslation(this) }
        runCatching {
            android.util.Log.i(
                "GpTranslation",
                "reader open: " + com.gprayer.app.core.TranslationRepository.debugLine(this)
            )
        }
        setContentView(R.layout.activity_quran_reader)
        palette = Palette.of(this)
        applyPaletteToStatusBar()

        surah = intent.getIntExtra(EXTRA_SURAH, 1).coerceIn(1, QuranMeta.SURAH_COUNT)
        // لا يوجد آية محددة؟ نكمّل من آخر آية محفوظة لنفس السورة — نفس الآية اللي
        // صفحات المصحف وقفت عليها، مش أول آية في أقرب صفحة
        val savedAyah = if (!intent.hasExtra(EXTRA_AYAH) && Prefs.continueSurah == surah) {
            Prefs.continueAyah
        } else {
            0
        }
        val startAyah = (intent.getIntExtra(EXTRA_AYAH, savedAyah.takeIf { it > 0 } ?: 1))
            .coerceIn(1, QuranMeta.ayahCounts[surah - 1])
        val startPage = intent.getIntExtra(EXTRA_PAGE, 0)

        verseSurah = surah
        verseAyah = startAyah
        currentAyah = startAyah

        topBar = findViewById(R.id.readerTopBar)
        topTitle = findViewById(R.id.topTitle)
        Fonts.body(topTitle, this, true)

        pager = findViewById(R.id.pagePager)
        pageList = findViewById(R.id.pageList)
        pageList.setOnScrollChangeListener { _, _, y, _, _ -> onContinuousScroll(y) }
        // SPEC: the place is the same in both modes — scrolling moves the page, turning keeps it.
        pageList.setOnTouchListener { _, _ -> stopAutoScroll(); false }
        pager.setOnTouchListener { _, _ -> stopAutoScroll(); false }
        pager.offscreenPageLimit = 1
        // SPEC: the mushaf reads right to left, so the pager does too - otherwise the pages
        // turn the wrong way in Arabic, Persian and Urdu.
        pager.layoutDirection =
            if (com.gprayer.app.core.LocaleHelper.isRtl(this)) View.LAYOUT_DIRECTION_RTL
            else View.LAYOUT_DIRECTION_LTR
        pager.registerOnPageChangeCallback(object : ViewPager2.OnPageChangeCallback() {
            override fun onPageSelected(position: Int) {
                val page = pageOfPosition(position)
                if (page == currentPage && pageMode) return
                currentPage = page
                Prefs.quranLastPage = page
                clearVerseHighlight()
                attachListening()
                paintReadingProgress()
                val first = firstVerseOf(page)
                if (first != null) {
                    verseSurah = first.first
                    verseAyah = first.second
                    currentAyah = first.second
                }
                updateStatus()
                paintBar()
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
        attachListening()
        paintBar()
        // بند ١٨: الوصول من بره (سطر الإعدادات) بيفتح نفس الدرج على طول
        if (intent.getBooleanExtra(EXTRA_OPEN_PANEL, false)) {
            findViewById<View>(R.id.readerRoot)?.post { runCatching { openPanel() } }
        }
        paintReadingProgress()
        offerContinue(intent.hasExtra(EXTRA_PAGE) || intent.hasExtra(EXTRA_AYAH))
        recordReading()
    }

    /** The two strips: the index and where you are on top, the verse actions below. */
    /** Back leaves the page for the Quran, not the whole app. */
    private fun wireBack() {
        onBackPressedDispatcher.addCallback(this, object : androidx.activity.OnBackPressedCallback(true) {
            override fun handleOnBackPressed() {
                // قرار محمد (٢٨ ديسمبر): الرجوع يقفل الكارت الأول، وبعده الدرج، وبعدها الشاشة
                val b = verseBalloon
                if (b != null && b.isCardOpen()) {
                    b.closeCard()
                    return
                }
                if (b != null && b.isShowing()) {
                    b.dismiss()
                    clearSelection()
                    return
                }
                // الدرج الأول: لو مفتوح، الرجوع بيقفله مش بيخرج من الشاشة
                if (panelOpen) {
                    closePanel()
                    return
                }
                // the reader's back leaves the reading mode first, then the screen
                if (Prefs.quranLargeReading) {
                    leaveLargeReading()
                    return
                }
                if (isTaskRoot) {
                    startActivity(Intent(this@QuranReaderActivity, QuranActivity::class.java))
                }
                finish()
            }
        })
    }

    private fun wireChrome() {
        // SPEC: the chrome is one top bar and one bottom bar, both wired in paintToolbar.
    }

    /**
     * SPEC: reader v19 — the toolbar and the recitation bar come and go together, and both
     * float over the page: nothing above or below the text ever changes height.
     */
    internal fun setChrome(show: Boolean) {
        // قرار محمد (١ يناير): شريط الأدوات ظاهر دايماً في القارئ — رفض فكرة «المس النص
        // لإظهار الشريط» لأن اللمس بقى بيفتح البالونة. المعامل بقى بلا تأثير على الشريط
        // العلوي: بيتظهر مرة واحدة ومايختفيش مع السكون.
        chromeVisible = true
        val strips = listOf(topBar)
        handler.removeCallbacks(hideChrome)
        // بند ٢٣: مفتاح «شريط التلاوة» في الدرج بيحكم ظهوره — الافتراضي ظاهر.
        recitationBar.visibility =
            if (com.gprayer.app.core.Prefs.quranShowRecitationBar) View.VISIBLE else View.GONE
        for (view in strips) {
            if (view.visibility != View.VISIBLE) {
                view.visibility = View.VISIBLE
                // SPEC: v20 — fade with an 8dp rise, 200ms ease-out, never a snap.
                view.alpha = 0f
                view.translationY = 8f * resources.displayMetrics.density
                view.animate().alpha(1f).translationY(0f).setDuration(200L).start()
            }
        }
        // the tail is the panel's door, so it stays - unless a sheet is already covering the page
        tailVisibility()
    }

    /** The tail is the page's only door, so it shows whenever the page is alone. */
    private fun tailVisibility() {
        val show = !panelOpen
        findViewById<View>(R.id.chromeHandle)?.visibility = if (show) View.VISIBLE else View.GONE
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

    /**
     * SPEC: the one top bar says where the reader is - the surah, the juz and the page - and
     * nothing repeats it: the page's number is not drawn anywhere else on the screen.
     */
    private fun updateStatus() {
        val name = if (pageMode) {
            QuranMeta.name(QuranPages.surahOfPage(this, currentPage))
        } else {
            QuranMeta.name(surah)
        }
        val juz = QuranPages.juzOfPage(this, currentPage)
        // SPEC (محمد): الشريط العلوي في المصحف النصي مالوش غير اسم السورة. الجزء ورقم
        // الصفحة ومدخل الدرج نزلوا للشريط السفلي، زي وضع الصور بالحرف.
        topTitle.text = name
        bandSurah?.text = name
        bandJuz?.text = com.gprayer.app.core.Texts.juz(Digits.of(juz))
        bandPage?.text = Digits.of(currentPage)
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
        applySpread()
        applyReadingMode()
        pager.visibility = if (Prefs.quranContinuous || Prefs.quranLargeReading) View.GONE else View.VISIBLE
        zoomed = false
        pager.isUserInputEnabled = true
        pager.adapter = PagesAdapter()
        pager.setCurrentItem(positionOfPage(currentPage).coerceIn(0, pagerCount() - 1), animate)
        pager.setBackgroundColor(paperColor())
        updateStatus()
    }

    /** The sheet's own paper colour, so the screen and the page read as one piece. */
    private fun paperColor(): Int = if (palette.night) 0xFF14110E.toInt() else 0xFFF7F1E4.toInt()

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

    /**
     * One page of the mushaf: the printed page when it is on the device, and the app's own
     * written page only until the pack that holds it has been fetched once.
     */
    private fun pageView(page: Int): View = writtenPage(page)

    /** The written page: the same page of the mushaf, set in the app's own script font. */
    private fun writtenPage(page: Int): View {
        val view = com.gprayer.app.ui.views.WrittenPageView(this)
        view.layoutParams = FrameLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT,
            ViewGroup.LayoutParams.MATCH_PARENT
        )
        view.tag = "text_$page"
        view.setPage(this, page, palette)
        // صفحة جديدة = مفيش ظل. لو التلاوة شغالة وبتتلا آية على الصفحة دي، الظل بيتحط
        // مع البناء مش بعد ما المستخدم يلاحظ إنه اختفى.
        recitation?.state?.let { st ->
            if (!st.idle && st.ayah > 0 && view.holdsVerse(st.surah.coerceAtLeast(1), st.ayah)) {
                val tint = (palette.gold and 0x00FFFFFF) or 0x3D000000
                view.post {
                    if (view.holdsVerse(st.surah.coerceAtLeast(1), st.ayah)) {
                        view.highlightVerse(st.surah.coerceAtLeast(1), st.ayah, tint, "playing")
                    }
                }
            }
        }
        view.onPageTouchDown = { stopAutoScroll() }
        view.onPageTap = {
            if (selection != null) clearSelection() else setChrome(!chromeVisible)
        }
        // SPEC: the handle is the second, explicit way back to the tools.
        // SPEC: the tail is the one panel's door now, not the old chrome's
        findViewById<View>(R.id.chromeHandle)?.setOnClickListener { openPanel() }
        // قرار محمد (٢٩ ديسمبر): الضغط المطول بقى يفتح البالونة الجديدة نفسها —
        // الشريط القديم (١٢ ليبل) اتشال من هنا، ومكان الملاحظة والحفظ بقى في البالونة.
        view.onAyahLongPress = { vs, va -> openVerse(vs, va) }
        // SPEC (محمد): لا يوجد شريط كلمة في القارئ. الكلمة المختارة بتوصل للنسخ/المشاركة من
        // `selectedWord()` وقت ما المستخدم يطلبها، من غير شريط بيتفتح لوحده.
        view.onWordSelected = { _, _, _ -> }
        view.onAyahRangeChanged = { vs, from, to -> selectVerse(vs, from, to) }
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
        head.text = getString(R.string.translation_title) + " · " +
            (translation?.nameAr ?: "") + " · " + com.gprayer.app.core.TranslationRepository.credit(this)
        head.textDirection = if (translation?.isRtl == true) View.TEXT_DIRECTION_RTL else View.TEXT_DIRECTION_LTR
        head.textSize = 11f
        head.setTextColor(palette.muted)
        head.textDirection = View.TEXT_DIRECTION_LTR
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
                    val text = com.gprayer.app.core.TranslationRepository.ayah(this, surah, ayah)
                    if (text.isBlank()) continue
                    val row = TextView(this)
                    row.text = "${surah}:${ayah}  $text"
                    row.textSize = 12.5f
                    row.setTextColor(palette.text)
                    row.textDirection = View.TEXT_DIRECTION_LTR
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
        super.onPause()
    }

    // ------------------------------------------------------------------ selection

    private var selection: Triple<Int, Int, Int>? = null
    private var selectionBar: View? = null

    /** The verse the reader long-pressed, and the small bar that acts on it. */
    private fun selectVerse(surahNumber: Int, ayahNumber: Int, toAyah: Int = ayahNumber) {
        selection = Triple(surahNumber, ayahNumber, toAyah)
        for (page in pageViews()) {
            if (toAyah == ayahNumber) page.selectVerse(surahNumber, ayahNumber)
            else page.selectRange(surahNumber, ayahNumber, toAyah)
        }
        showSelectionBar(surahNumber, ayahNumber, toAyah)
    }

    /**
     * SPEC: the reader picks a word on the page and the bar acts on it. The word is what copy and
     * share take; every other door on the bar is the verse the word sits in.
     */
    private fun showWordBar(surahNumber: Int, ayahNumber: Int) {
        selection = Triple(surahNumber, ayahNumber, ayahNumber)
        showSelectionBar(surahNumber, ayahNumber, ayahNumber)
    }

    /** The words the reader picked on the page, if the hold landed on one. */
    private fun pickedWords(): String =
        pageViews().firstNotNullOfOrNull { view -> view.selectedWord().takeIf { it.isNotBlank() } }.orEmpty()

    private fun copyPicked(words: String) {
        val clipboard = getSystemService(android.content.Context.CLIPBOARD_SERVICE)
            as android.content.ClipboardManager
        clipboard.setPrimaryClip(android.content.ClipData.newPlainText("GPrayer", words))
        Toast.makeText(this, R.string.sel_copied, Toast.LENGTH_SHORT).show()
    }

    private fun sharePicked(words: String) {
        val send = android.content.Intent(android.content.Intent.ACTION_SEND).apply {
            type = "text/plain"
            putExtra(android.content.Intent.EXTRA_TEXT, words)
        }
        startActivity(android.content.Intent.createChooser(send, getString(R.string.sel_share)))
    }

    private fun clearSelection() {
        if (selection == null) return
        selection = null
        for (page in pageViews()) {
            page.clearSelection()
            page.clearWordSelection()
        }
        (selectionBar?.parent as? android.view.ViewGroup)?.removeView(selectionBar)
        selectionBar = null
    }

    /**
     * SPEC: the bar is small and sits over the page - copy, share, mark, tafsir, translation,
     * hifz and listening from here - and any tap on the page puts it away.
     */
    private fun showSelectionBar(surahNumber: Int, ayahNumber: Int, toAyah: Int = ayahNumber) {
        (selectionBar?.parent as? android.view.ViewGroup)?.removeView(selectionBar)
        val root = findViewById<android.view.ViewGroup>(R.id.readerRoot)
        val bar = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER
            setBackgroundColor(palette.card)
            setPadding(dp(4f), dp(2f), dp(4f), dp(2f))
        }
        val actions = listOf<Pair<Int, () -> Unit>>(
            R.string.sel_copy to {
                val picked = pickedWords()
                if (picked.isNotBlank()) copyPicked(picked) else copyVerse(surahNumber, ayahNumber, toAyah)
                clearSelection()
            },
            R.string.sel_share to {
                val picked = pickedWords()
                if (picked.isNotBlank()) sharePicked(picked) else shareVerse(surahNumber, ayahNumber, toAyah)
                clearSelection()
            },
            R.string.sel_mark to { markSelectedVerse(surahNumber, ayahNumber); clearSelection() },
            R.string.sel_note to { editNote(surahNumber, ayahNumber); clearSelection() },
            R.string.sel_tafsir to { showAyah(surahNumber, ayahNumber); clearSelection() },
            R.string.balloon_irab to {
                AyahSourceDialog.show(this, palette, com.gprayer.app.core.QuranSources.IRAB, surahNumber, ayahNumber)
                clearSelection()
            },
            R.string.balloon_balagha to {
                AyahSourceDialog.show(this, palette, com.gprayer.app.core.QuranSources.BALAGHA, surahNumber, ayahNumber)
                clearSelection()
            },
            R.string.balloon_asbab to { showAyah(surahNumber, ayahNumber, TafsirSheet.TAB_ASBAB); clearSelection() },
            // قوائم قديمة اتشالت (طلب محمد): كل بند هنا بيعمل حاجة فعلية على طول
            R.string.drawer_tajweed to { toggleTajweed(); clearSelection() },
            R.string.sel_translate to {
                startActivity(Intent(this, SettingsActivity::class.java))
                clearSelection()
            },
            R.string.sel_hifz to {
                startActivity(Intent(this, HifzTestActivity::class.java))
                clearSelection()
            },
            R.string.sel_listen to {
                controller().play(surahNumber, ayahNumber, ayahNumber)
                showFullPlayer()
                clearSelection()
            },
            // قرار محمد (٢ يناير): أيقونتان جديدتان — «التمرير» بنافذته، و«مصحف الصور».
            R.string.balloon_scroll to {
                showScrollSheet()
                clearSelection()
            },
            R.string.balloon_mode_image to {
                startActivity(
                    android.content.Intent(this, MushafReaderActivity::class.java)
                        .putExtra(MushafReaderActivity.EXTRA_SURAH, surahNumber)
                        .putExtra(MushafReaderActivity.EXTRA_AYAH, ayahNumber)
                )
                clearSelection()
            }
        )
        // صفين مش صف: عشرة أزرار في سطر واحد على ٣٦٠dp كان آخرها بيتقص، والمستخدم مش
        // مطلوب منه يخمّن إن فيه سحب. ٥ فوق و٥ تحت = كلهم ظاهرين، وكل صف بيسحب لوحده
        // كاحتياطي على شاشة أضيق.
        bar.orientation = LinearLayout.VERTICAL
        val labels = actions.map { (label, action) ->
            TextView(this).apply {
                text = getString(label)
                textSize = 12f
                setTextColor(palette.text)
                maxLines = 1
                isSingleLine = true
                setPadding(dp(10f), dp(10f), dp(10f), dp(10f))
                Fonts.body(this, this@QuranReaderActivity, true)
                setOnClickListener { action() }
            }
        }
        labels.chunked(7).forEach { chunk ->
            val line = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
            chunk.forEach { line.addView(it) }
            bar.addView(android.widget.HorizontalScrollView(this).apply {
                isHorizontalScrollBarEnabled = false
                addView(line)
            }, LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT
            ))
        }
        val scroller = bar
        val params = android.widget.FrameLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT,
            ViewGroup.LayoutParams.WRAP_CONTENT
        ).apply {
            gravity = Gravity.BOTTOM or Gravity.CENTER_HORIZONTAL
            bottomMargin = dp(64f)
        }
        root.addView(scroller, params)
        selectionBar = scroller
    }

    /** A mark on the verse that was selected, not on the page it happens to sit on. */
    private fun markSelectedVerse(surahNumber: Int, ayahNumber: Int) {
        ReadingHistory.addMark(this, surahNumber, ayahNumber)
        Toast.makeText(this, R.string.bookmark_saved, Toast.LENGTH_SHORT).show()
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
    /** الـlistener اللي الشاشة بتحطه على المشغّل المشترك — بيتشال في onDestroy (بند ٥٨). */
    private var controllerListener: com.gprayer.app.core.RecitationController.Listener? = null
    private var listening: com.gprayer.app.ui.RecitationHighlight? = null

    /** SPEC: the page follows the sound — wired once, after the controller exists. */
    private fun attachListening() {
        if (listening != null) return
        listening = com.gprayer.app.ui.RecitationHighlight(
            findViewById(R.id.readerRoot),
            controller(),
            pageOf = { s, a -> QuranPages.pageOf(this, s, a) },
            currentPage = { currentPage },
            turnTo = { s, a -> goToVerseWithoutClosingTheSheet(s, a) },
            visiblePages = { shownPages() }
        ).also { it.attach() }
    }

    /** The turn the recitation needs: it keeps the tools sheet open, unlike a manual jump. */
    internal fun goToVerseWithoutClosingTheSheet(surahNumber: Int, ayahNumber: Int) {
        verseSurah = surahNumber
        verseAyah = ayahNumber
        followPage(QuranPages.pageOf(this, surahNumber, ayahNumber).coerceIn(1, QuranPages.PAGE_COUNT))
    }

    /**
     * SPEC (محمد، ٢٩ ديسمبر): الصفحة اللي الصوت وصلها هي الصفحة اللي على الشاشة — بغض النظر
     * عن وضع القراءة. في التمرير المستمر بنزحلق الشيت؛ في وضع الصفحات بنقلب الـpager.
     * قبل كده كان فيه مسارين، وواحد منهم بيحرّك حاجة مخفية.
     */
    internal fun followPage(page: Int) {
        currentPage = page.coerceIn(1, QuranPages.PAGE_COUNT)
        verseSurah = QuranPages.surahOfPage(this, currentPage)
        verseAyah = firstVerseOf(currentPage)?.second ?: 1
        val continuous = Prefs.quranContinuous && ::pageList.isInitialized &&
            pageList.visibility == View.VISIBLE
        if (continuous) {
            val column = findViewById<LinearLayout>(R.id.pageColumn)
            val first = (column.getChildAt(0)?.tag as? String)?.removePrefix("cont_")?.toIntOrNull()
            val last = (column.getChildAt(column.childCount - 1)?.tag as? String)
                ?.removePrefix("cont_")?.toIntOrNull()
            if (first == null || last == null || currentPage < first || currentPage > last) {
                // الصفحة بره النافذة المحمّلة: بنعيد بناء الشيت حواليها (fillContinuous بتحط
                // الشيت عند الصفحة نفسها)، وبعدين نعيد الظل لأن الصفحات اتبنت من جديد.
                fillContinuous(currentPage)
                pageList.postDelayed({ paintPlayingState() }, 120L)
            } else {
                pageList.smoothScrollTo(0, (currentPage - first) * continuousPageHeight())
            }
        } else {
            pager.setCurrentItem(positionOfPage(currentPage).coerceIn(0, pagerCount() - 1), true)
        }
        updateStatus()
        paintBar()
    }

    /** The wash of the verse the sound is on, from the controller's own state. */
    private fun paintPlayingState() {
        val state = recitation?.state ?: return
        if (state.idle || state.ayah <= 0) return
        paintPlaying(state.surah.coerceAtLeast(1), state.ayah)
    }

    private fun openVerse(surahNumber: Int, ayahNumber: Int) {
        // عيب محمد (٢٨ ديسمبر): شيت النصوص القديم (TafsirSheet) كان بيفضل مفتوح فوق البالونة.
        // أي ضغطة على آية تقفل أي شيت قديم الأول، وبعدها البالونة هي اللي تظهر.
        runCatching { closeTafsir() }
        verseSurah = surahNumber
        verseAyah = ayahNumber
        paintVerseHighlight(surahNumber, ayahNumber)
        if (surahNumber == surah) currentAyah = ayahNumber
        updateStatus()
        // قرار محمد: القارئ النصي بيستخدم نفس البالونة، مفيش قايمة قديمة
        val b = verseBalloon ?: com.gprayer.app.ui.AyahBalloon(
            this,
            palette,
            onMark = { s2, a2 -> markVerse(s2, a2) },
            onListen = { s2, a2 ->
                // «سماع» من البالونة: تشغيل فعلي من الآية دي + المشغل الكبير — مفيش شيت قديم
                verseSurah = s2
                verseAyah = a2
                controller().play(s2, a2, a2)
                showFullPlayer()
            }
        ).also { fresh ->
            fresh.onTajweed = { toggleTajweed() }
            fresh.onNote = { s2, a2 -> editNote(s2, a2) }
            fresh.onHifz = { _, _ -> startActivity(Intent(this, HifzTestActivity::class.java)) }
            val host = findViewById<android.view.ViewGroup>(android.R.id.content)
            host.addView(fresh.container, android.widget.FrameLayout.LayoutParams(
                android.view.ViewGroup.LayoutParams.MATCH_PARENT,
                android.view.ViewGroup.LayoutParams.MATCH_PARENT
            ).apply { gravity = android.view.Gravity.BOTTOM })
            // شريط القارئ + شريط الصفحة ≈ ١١٠dp: الدرج يقف فوقهم بالظبط
            fresh.setBottomInset(dp(110f))
            verseBalloon = fresh
        }
        b.show(surahNumber, ayahNumber)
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
        if (target.width <= 0 || target.height <= 0) return
        val density = resources.displayMetrics.density
        val header = (34 * density).toInt()
        val bitmap = android.graphics.Bitmap.createBitmap(
            target.width, target.height + header, android.graphics.Bitmap.Config.ARGB_8888
        )
        val canvas = android.graphics.Canvas(bitmap)
        canvas.drawColor(palette.bgDeep)
        // The page sits below the header band, never under the title.
        canvas.save()
        canvas.translate(0f, header.toFloat())
        target.draw(canvas)
        canvas.restore()
        val paint = android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG).apply {
            color = palette.gold
            textSize = 13 * density
            textAlign = android.graphics.Paint.Align.CENTER
        }
        val surah = QuranPages.surahOfPage(this, page)
        val label = getString(
            R.string.share_page_label,
            QuranMeta.name(surah.coerceIn(1, QuranMeta.SURAH_COUNT)),
            com.gprayer.app.core.Digits.of(page)
        )
        canvas.drawText(label, bitmap.width / 2f, header - 10 * density, paint)
        ShareCard.shareBitmap(this, bitmap, "page-$page")
    }

    private fun shareVerse(surahNumber: Int, ayahNumber: Int, toAyah: Int = ayahNumber) {
        val span = com.gprayer.app.core.AyahShare.Span(surahNumber, ayahNumber, toAyah)
        if (com.gprayer.app.core.AyahShare.shareText(this, span, getString(R.string.share_ayah))) {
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

    /** SPEC: tapping a verse opens the tafsir sheet — commentary and occasion, one sheet. */
    internal fun showAyah(
        surahNumber: Int,
        ayahNumber: Int,
        tab: Int = TafsirSheet.TAB_MENU
    ) {
        closeTafsir()
        // `closeTafsir()` بينادي `clearVerseHighlight()`، فالتظليل اللي اتحط قبل النداء ده
        // كان بيتشال في نفس اللحظة — الظل ما كانش بيوصل للشاشة أصلاً. بنحطه بعد الإغلاق.
        paintVerseHighlight(surahNumber, ayahNumber)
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
                finishedVerse = null
                silentRetryKey = null
                lastTo = ayahNumber
                stopAutoScroll()
                controller().play(surahNumber, ayahNumber)
                setChrome(true)
            },
            startTab = tab
        ).build()
        (findViewById<ViewGroup>(R.id.readerRoot)).addView(overlay)
        tafsirOverlay = overlay
    }

    /** The light wash under the verse whose sheet is open, on whichever page view holds it. */
    internal fun paintVerseHighlight(surahNumber: Int, ayahNumber: Int) {
        val tint = (palette.gold and 0x00FFFFFF) or 0x33000000
        for (view in pageViews()) view.highlightVerse(surahNumber, ayahNumber, tint, "selected")
    }

    internal fun clearVerseHighlight() {
        for (view in pageViews()) view.clearHighlight("selected")
    }

    /** ظل التلاوة مفتاحه `playing`، منفصل عن التحديد. */
    private fun paintPlaying(surahNumber: Int, ayahNumber: Int) {
        val tint = (palette.gold and 0x00FFFFFF) or 0x3D000000
        for (view in visiblePageViews()) view.highlightVerse(surahNumber, ayahNumber, tint, "playing")
    }

    private fun clearPlaying() {
        for (view in pageViews()) view.clearHighlight("playing")
    }

    /** الظل بيتحسب للصفحات اللي على الشاشة بس (بند ٤٣). */

    /** The printed pages in front of the reader: one page, or the two of the spread. */
    private fun shownPages(): List<Int> = if (twoPage) {
        val first = com.gprayer.app.core.ReaderSpread.firstPage(
            com.gprayer.app.core.ReaderSpread.positionOf(currentPage)
        )
        listOf(first, first + 1).filter { it in 1..QuranPages.PAGE_COUNT }
    } else {
        listOf(currentPage)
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

    /**
     * بند ٤٣ (من المراجعة): الظل كان بيتحسب على **كل** الصفحات المحمّلة (٢٤ صفحة في التمرير
     * المستمر) ومرتين لكل آية — ده اللي كان بيتهنّج مع التلاوة. اللي بيتشاف هو اللي بيتظلل:
     * الصفحة (أو صفحتي العرض المزدوج) اللي على الشاشة بس.
     */
    private fun visiblePageViews(): List<com.gprayer.app.ui.views.WrittenPageView> {
        val all = pageViews()
        if (all.size <= 2) return all
        val onScreen = all.filter { it.isShown && it.height > 0 && it.top < findViewById<View>(R.id.readerRoot).height && it.bottom > 0 }
        return if (onScreen.isEmpty()) all else onScreen
    }

    internal fun closeTafsir() {
        // التحديد مش تابع لحياة الشيت: قفله ما يمسحش ظل الآية المختارة.
        val overlay = tafsirOverlay ?: return
        (overlay.parent as? ViewGroup)?.removeView(overlay)
        tafsirOverlay = null
    }

    /**
     * SPEC: the note of one verse, kept on this device. Empty text deletes it, so there is no
     * way to leave an invisible note behind.
     */
    internal fun editNote(surahNumber: Int, ayahNumber: Int) {
        com.gprayer.app.core.AyahNotes.editDialog(this, surahNumber, ayahNumber) {
            showAyah(surahNumber, ayahNumber)
        }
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
        // the mode is remembered: opening the text reader is choosing it
        Prefs.mushafTextMode = true
        toolbar = findViewById(R.id.readerToolbar)
        recitationBar = findViewById(R.id.recitationBar)
        paintToolbar()
        paintRecitationBar()
        setChrome(false)
        wirePanel()
        buildBottomBand()
    }

    // ---------------------------------------------------------------- the one panel

    private var panel: View? = null
    private var panelOpen = false

    /**
     * SPEC: the reading screen carries no buttons and no menus. The page is the screen; the one
     * panel holds every tool, and the small translucent tail at the foot opens it.
     */
    private fun wirePanel() {
        val root = findViewById<ViewGroup>(R.id.readerRoot)
        val view = ReaderPanel(
            this, palette,
            { index -> onPanelCell(index) },
            { closePanel() },
            { which -> onDisplayRow(which) },
            { runCatching { com.gprayer.app.core.QuranAudio.reciters(this).filter { it.complete } }
                .getOrDefault(emptyList()) },
            {
                // السطر بيعرض اسم القارئ الحالي بالعربي، مش كود الملف
                com.gprayer.app.core.QuranAudio.displayName(this, com.gprayer.app.core.QuranAudio.reciter(this, com.gprayer.app.core.Prefs.quranReciter))
                    ?: com.gprayer.app.core.Prefs.quranReciter
            },
            { code ->
                // اختيار القارئ من القائمة المنسدلة جوه الدرج: يتقفل والسطر يعرض الاسم الجديد
                val all = runCatching { com.gprayer.app.core.QuranAudio.reciters(this) }
                    .getOrDefault(emptyList())
                val which = all.indexOfFirst { it.code == code }
                if (which >= 0) applyReciter(all, which)
            },
            { which -> pickReadingMode(which) },
            { readingMode() },
            showRecitationBar = { com.gprayer.app.core.Prefs.quranShowRecitationBar },
            onShowRecitationBar = { on ->
                com.gprayer.app.core.Prefs.quranShowRecitationBar = on
                recitationBar.visibility = if (on) View.VISIBLE else View.GONE
            },
            reduceMotionOn = { com.gprayer.app.core.Prefs.reduceMotion },
            onReduceMotion = { on -> com.gprayer.app.core.Prefs.reduceMotion = on }
        ).attach(root)
        view.visibility = View.GONE
        panel = view
        // the page keeps nothing above it: the strip of four doors and the gear are gone
        findViewById<View>(R.id.readerToolbar)?.visibility = View.GONE
        findViewById<View>(R.id.topDisplay)?.visibility = View.GONE
        // SPEC (محمد): مدخل الدرج بقى في الشريط السفلي، فالذيل القديم بيتشال
        findViewById<View>(R.id.chromeHandle)?.visibility = View.GONE
    }

    /**
     * SPEC (محمد): الشريط السفلي في المصحف النصي بنفس ترتيب وضع الصور — مدخل الدرج على
     * اليمين، وبعده اسم السورة والجزء ورقم الصفحة. الشريط العلوي بيفضل باسم السورة بس.
     */
    private fun buildBottomBand() {
        val root = findViewById<ViewGroup>(R.id.readerRoot)
        val density = resources.displayMetrics.density
        fun dp(v: Float) = (v * density + 0.5f).toInt()
        val band = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(10f), dp(6f), dp(10f), dp(6f))
            background = GradientDrawable().apply {
                setColor(palette.card)
                cornerRadius = 20f * density
            }
        }
        // مدخل الدرج: نفس الشكل اللي في وضع الصور — تلات شرط جوه دايرة
        val door = FrameLayout(this).apply {
            background = ContextCompat.getDrawable(this@QuranReaderActivity, R.drawable.bg_drawer_button)
            contentDescription = getString(R.string.mushaf_browse)
            setOnClickListener { openPanel() }
        }
        val bars = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER
        }
        for (i in 0 until 3) {
            bars.addView(View(this).apply {
                setBackgroundColor(palette.text)
            }, LinearLayout.LayoutParams(dp(24f), dp(2.5f)).apply { topMargin = if (i == 0) 0 else dp(4f) })
        }
        door.addView(bars, FrameLayout.LayoutParams(dp(24f), FrameLayout.LayoutParams.WRAP_CONTENT, Gravity.CENTER))
        band.addView(door, LinearLayout.LayoutParams(dp(44f), dp(44f)))

        fun label(text: String, size: Float, color: Int, weight: Float) = TextView(this).apply {
            this.text = text
            textSize = size
            setTextColor(color)
            gravity = Gravity.CENTER
            Fonts.body(this, this@QuranReaderActivity, weight >= 0.5f)
            layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, weight)
        }
        val surahView = label("", 13f, palette.text, 1f)
        val juzView = label("", 12f, palette.muted, 0.7f)
        val pageView = label("", 12f, palette.gold, 0.6f)
        bandSurah = surahView
        bandJuz = juzView
        bandPage = pageView
        band.addView(juzView)
        band.addView(surahView)
        band.addView(pageView)
        root.addView(band, FrameLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT
        ).apply {
            gravity = Gravity.BOTTOM
            marginStart = dp(10f)
            marginEnd = dp(10f)
            bottomMargin = dp(10f)
        })
        band.setOnClickListener { openPanel() }
        bottomBand = band
    }

    /** صفوف «العرض» في الدرج: طريقة العرض · حجم الخط · السرعة · الاتجاه · الوضع الليلي. */
    private fun onDisplayRow(which: Int) {
        when (which) {
            ReaderPanel.DISPLAY_MODE -> {
                Prefs.mushafTextMode = false
                startActivity(
                    android.content.Intent(this, MushafReaderActivity::class.java)
                        .putExtra(MushafReaderActivity.EXTRA_PAGE, currentPage)
                )
                finish()
            }
            ReaderPanel.DISPLAY_FONT -> {
                val steps = listOf(0.85f, 1f, 1.15f, 1.3f, 1.5f)
                val next = steps.firstOrNull { it > Prefs.fontScale + 0.01f } ?: steps.first()
                Prefs.fontScale = next
                recreate()
            }
            ReaderPanel.DISPLAY_SPEED -> showSpeedChooser()
            ReaderPanel.DISPLAY_DIRECTION -> Toast.makeText(
                this,
                getString(R.string.mushaf_vertical_next),
                Toast.LENGTH_SHORT
            ).show()
            ReaderPanel.DISPLAY_NIGHT -> {
                Prefs.themeMode = if (Prefs.themeMode == "night") "day" else "night"
                recreate()
            }
        }
        closePanel()
    }

    /**
     * بند ١٨ (3.0.0): وضع القراءة بيتغيّر من الدرج. نفس السلوك اللي كان في الإعدادات:
     * صفحة المطبوع، تمرير مستمر، أو قراءة كبيرة — والمكان بيتحفظ زي ما هو.
     */
    internal fun readingMode(): Int = when {
        Prefs.quranLargeReading -> 2
        Prefs.quranContinuous -> 1
        else -> 0
    }

    internal fun pickReadingMode(which: Int) {
        Prefs.quranLargeReading = which == 2
        Prefs.quranContinuous = which == 1
        runCatching { applyReadingMode() }
        runCatching { reloadPage() }
    }

    /** Opens the panel from the foot of the page, over the page, without leaving it. */
    internal fun openPanel() {
        // الدرج بياخد الشاشة: البالونة تتقفل الأول (خطأ ١ في جولة الاستخدام)
        verseBalloon?.dismiss()
        val view = panel ?: return
        if (panelOpen) return
        panelOpen = true
        findViewById<View>(R.id.chromeHandle)?.visibility = View.GONE
        view.visibility = View.VISIBLE
        // التمرير التلقائي بيُتحكم فيه من الدرج بس: صف + شرائح السرعة الأربعة.
        (view as? android.view.ViewGroup)?.let { addAutoScrollToDrawer(it) }
        // الدرج بيطلع من الجنب: يزحف من ناحية النهاية للداخل
        view.post {
            // بند ٢٣: «تقليل الحركة» بيشيل انزلاق الدرج — الظهور مباشر.
            if (com.gprayer.app.core.Prefs.reduceMotion) {
                view.translationX = 0f
            } else {
                view.translationX = view.width.toFloat()
                view.animate().translationX(0f).setDuration(220).start()
            }
        }
    }

    internal fun isPanelOpenForTest(): Boolean = panelOpen

    /** The X in the panel's header, for the test that closes the panel with it. */

    /** The recitation's state and the player's position, for the listen tab's diagnostic line. */
    /** The recitation, for tests that prove the page follows the sound on the real screen. */
    internal fun recitationForTest(): com.gprayer.app.core.RecitationController = controller()

    /** The page in front of the reader, and the view that draws it. */
    internal fun pageForTest(): Int = currentPage

    /** Whether the verse sheet is on the screen, for the gesture tests. */
    internal fun isVerseSheetOpenForTest(): Boolean = tafsirOverlay != null
    internal fun pageViewForTest(): com.gprayer.app.ui.views.WrittenPageView? =
        pageViews().firstOrNull { it.tag == "text_$currentPage" } ?: pageViews().firstOrNull()

    /** The panel view, for tests that prove the screen opens and closes it. */
    internal fun panelView(): View? = panel

    internal fun closePanel() {
        val view = panel ?: return
        if (!panelOpen) return
        panelOpen = false
        if (com.gprayer.app.core.Prefs.reduceMotion) {
            view.visibility = View.GONE
            return
        }
        view.animate().translationX(view.width.toFloat()).setDuration(180)
            .withEndAction { view.visibility = View.GONE }
            .start()
    }

    /** Every cell opens a real screen; the panel only chooses. */
    private fun onPanelCell(index: Int) {
        closePanel()
        val page = currentPage
        val first = com.gprayer.app.core.QuranPages.rangeOf(this, page)?.first
        val surah = first?.first ?: 1
        val ayah = first?.second ?: 1
        when (index) {
            // SPEC (محمد): ٧ خلايا، لا يوجد تكرار مع الفقاعة
            ReaderPanel.CELL_MUSHAF -> {
                Prefs.mushafTextMode = false
                startActivity(
                    android.content.Intent(this, MushafReaderActivity::class.java)
                        .putExtra(MushafReaderActivity.EXTRA_PAGE, currentPage)
                )
                finish()
            }
            ReaderPanel.CELL_SEARCH -> startActivity(
                android.content.Intent(this, com.gprayer.app.ui.QuranSearchActivity::class.java)
            )
            ReaderPanel.CELL_INDEX -> startActivity(
                android.content.Intent(this, com.gprayer.app.ui.QuranActivity::class.java)
            )
            ReaderPanel.CELL_RECITER -> chooseReciter()
            ReaderPanel.CELL_MARKS -> startActivity(
                android.content.Intent(this, com.gprayer.app.ui.ReadingLogActivity::class.java)
                    .putExtra(com.gprayer.app.ui.ReadingLogActivity.EXTRA_MARKS_ONLY, true)
            )
            ReaderPanel.CELL_AUTOSCROLL -> toggleAutoScroll()
            // SPEC (محمد): تكرار الآية وظيفة مباشرة — كل ضغطة بتزوّد عدد المرات
            ReaderPanel.CELL_REPEAT -> {
                Prefs.mushafRepeat = (Prefs.mushafRepeat + 1) % 5
                // الإعداد لوحده مش كفاية: المشغّل هو اللي بيكرر، فلازم يتوصّل بيه
                val times = when (Prefs.mushafRepeat) {
                    1 -> 2
                    2 -> 3
                    3 -> 5
                    else -> 0
                }
                runCatching { controller().setRepeatAyah(times) }
                // نفس خريطة وضع الصور: ٤ = تكرار السورة
                val names = arrayOf(
                    getString(R.string.repeat_none),
                    getString(R.string.mushaf_repeat_2),
                    getString(R.string.mushaf_repeat_3),
                    getString(R.string.mushaf_repeat_5),
                    getString(R.string.mushaf_repeat_surah)
                )
                Toast.makeText(this, names[Prefs.mushafRepeat], Toast.LENGTH_SHORT).show()
            }
        }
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
        // SPEC: the top bar is the reader's own - back to the index, where you are, and the
        // display sheet. Nothing else sits above the page.
        topBar.background = paper
        findViewById<ImageButton>(R.id.topBack).apply {
            setColorFilter(palette.text)
            setOnClickListener { if (panelOpen) closePanel() else finish() }
        }
        findViewById<ImageButton>(R.id.topDisplay).apply {
            setColorFilter(palette.text)
            // إعدادات القراءة مكانها شاشة الضبط — مفيش شيت إعدادات جوه القارئ
            setOnClickListener {
                startActivity(Intent(this@QuranReaderActivity, SettingsActivity::class.java))
            }
        }
        // SPEC: one bottom bar, four labelled doors - a mark, the index, the recitation, and the
        // page as a picture. Everything else the reader can do is one tap inside them.
        val bar = listOf<Pair<Int, () -> Unit>>(
            R.id.barMarks to {
                startActivity(
                    Intent(this, ReadingLogActivity::class.java)
                        .putExtra(ReadingLogActivity.EXTRA_MARKS_ONLY, true)
                )
            },
            R.id.barIndex to { finish() },
            R.id.barListen to { toggleRecitation() },
            R.id.barShare to { sharePageAsImage(currentPage) }
        )
        for ((id, action) in bar) findViewById<View>(id).setOnClickListener { action() }
        for (icon in intArrayOf(R.id.barMarksIcon, R.id.barIndexIcon, R.id.barListenIcon, R.id.barShareIcon)) {
            findViewById<ImageButton>(icon).setColorFilter(palette.text)
        }
        for (label in intArrayOf(R.id.barMarksLabel, R.id.barIndexLabel, R.id.barListenLabel, R.id.barShareLabel)) {
            findViewById<TextView>(label).setTextColor(palette.muted)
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
            // اختيار القارئ من نفس الشريط: المستخدم كان مقفول على قارئ واحد
            isClickable = true
            setOnClickListener { chooseReciter() }
        }
        findViewById<TextView>(R.id.barTime).apply {
            setTextColor(palette.muted)
            // الضغط على الوقت بيفتح المشغل الكبير — نفس مشغل قارئ الصور
            isClickable = true
            setOnClickListener { showFullPlayer() }
        }
        findViewById<TextView>(R.id.barSpeed).apply {
            setTextColor(palette.gold)
            setOnClickListener { showFullPlayer() }
        }
        paintBar()
    }

    // محاولة صامتة واحدة قبل ما نقول للمستخدم إن فيه فشل: قارئ غير العجمي كان بيطلع توست
    // فشل في أول ضغطة وبعدها بيشتغل، والمستخدم يشوف رسالة فشل وهو في الآخر هيسمع.
    private var silentRetryKey: String? = null
    private var lastTo = 0
    // آخر آية وصلها التشغيل: الشريط مايرجعش لأول آية في الصفحة بعد ما السورة تخلص
    private var finishedVerse: Pair<Int, Int>? = null
    // آخر سورة/آية اتعرضوا في الشريط: التشغيل بياخد منهم بالظبط، مش من مصدر تاني
    private var barSurah = 0
    private var barAyah = 0

    private fun controller(): com.gprayer.app.core.RecitationController {
        recitation?.let { return it }
        val made = com.gprayer.app.core.RecitationController.shared(this)
        // بند ٥٨ (من المراجعة): الـlistener ده كان مجهول ومحدش بيشيله، فبيفضل مربوط
        // بالمشغّل المشترك بعد ما الشاشة تتقفل — بيمنع الـactivity من التجميع وبيشتغل
        // على واجهة ميتة. بقى محفوظ في حقل وبيتشال في onDestroy.
        val listener = object : com.gprayer.app.core.RecitationController.Listener {
            override fun onState(state: com.gprayer.app.core.RecitationState) {
                // «كمّل من حيث وقفت» يتبع التلاوة نفسها وهي شغالة، مش موضع الصفحة بس
                if (!state.idle && state.surah > 0 && state.ayah > 0) {
                    runCatching {
                        val playingPage = QuranPages.pageOf(this@QuranReaderActivity, state.surah, state.ayah)
                        if (playingPage in 1..QuranPages.PAGE_COUNT) {
                            Prefs.continuePage = playingPage
                            Prefs.continueSurah = state.surah
                            Prefs.continueAyah = state.ayah
                            Prefs.continueTime = System.currentTimeMillis()
                        }
                    }
                }
                paintBar()
                if (!state.idle) startBarTicker()
                // عيب محمد (٢٧ ديسمبر): كان التظليل بيتلخبط — لو الآية اللي بتتلا هي نفسها
                // المختارة كان بيتشال، والتحديد القديم يفضل ظاهر على آية تانية.
                // القاعدة دلوقتي: طول ما فيه تلاوة، **الآية اللي بتتلا هي الوحيدة** اللي
                // عليها ظل — التحديد يتشال، والصفحة تتبع الآية اللي بتتلا.
                // بند ١٠ (من المراجعة): الإيقاف المؤقت كان بيشيل الظل لأن `idle` = !playing،
                // فالوقف كان بيتعامل كأن التلاوة خلصت. `loaded` هو اللي بيفرّق: الملف لسه
                // متحمّل (واقف أو شغال) → الظل يفضل على الآية اللي وقف عندها. مسح الظل
                // بقى لما مفيش حاجة متحمّلة خلاص (وقف كامل).
                if (state.ayah > 0 && state.loaded) {
                    val ps = state.surah.coerceAtLeast(1)
                    clearVerseHighlight()
                    runCatching {
                        val playingPage = QuranPages.pageOf(this@QuranReaderActivity, ps, state.ayah)
                        // SPEC (محمد، ٢٩ ديسمبر): «التمرير يتبع الآية لو كانت تحت الشاشة».
                        // قبل كده كان بيحرّك الـpager، والـpager مخفي في التمرير المستمر،
                        // فالصفحة ما كانتش بتتحرك خالص. دلوقتي المسار واحد: followPage.
                        if (playingPage in 1..QuranPages.PAGE_COUNT && playingPage != currentPage) {
                            followPage(playingPage)
                        }
                    }
                    // SPEC (محمد، ٢٩ ديسمبر): القارئ اللي مالوش توقيتات آيات ماينفعش يتحطله ظل —
                    // الظل على آية غلط أسوأ من مفيش ظل. بنقول للمستخدم مرة واحدة.
                    if (state.timed) {
                        paintPlaying(ps, state.ayah)
                        pager.postDelayed({
                            runCatching { paintPlaying(ps, state.ayah) }
                        }, 260L)
                    } else if (noTimingNoticed != Prefs.quranReciter) {
                        noTimingNoticed = Prefs.quranReciter
                        Toast.makeText(
                            this@QuranReaderActivity,
                            R.string.rec_wash_needs_timing,
                            Toast.LENGTH_LONG
                        ).show()
                    }
                } else {
                    clearPlaying()
                }
            }

            override fun onRangeFinished() {
                // السورة خلصت: الرقم يفضل على آخر آية والشريط يبقى كامل
                val s = recitation?.state
                if (s != null && s.surah > 0 && s.ayah > 0) finishedVerse = s.surah to s.ayah
                paintBar()
            }

            override fun onError(
                error: com.gprayer.app.core.RecitationError,
                surah: Int,
                ayah: Int
            ) {
                // القارئ مش متقسم لآيات: بنقول للمستخدم إن التشغيل بدأ من أول السورة،
                // بدل ما يسكت ويسمع حاجة غير اللي اختارها.
                if (error == com.gprayer.app.core.RecitationError.NO_VERSE_TIMING) {
                    Toast.makeText(
                        this@QuranReaderActivity,
                        R.string.rec_no_verse_timing,
                        Toast.LENGTH_LONG
                    ).show()
                    paintBar()
                    return
                }
                // محاولة صامتة واحدة: لو نجحت لا يوجد توست
                if (error != com.gprayer.app.core.RecitationError.NOT_DOWNLOADED) {
                    val key = "$surah:$ayah:${Prefs.quranReciter}"
                    if (silentRetryKey != key) {
                        silentRetryKey = key
                        val to = if (lastTo >= ayah) lastTo else ayah
                        handler.postDelayed({ made.play(surah, ayah, to) }, 400L)
                        paintBar()
                        return
                    }
                    // لا يوجد رسالة غير لو الحالة النهائية فشل فعلًا: الأجهزة بتبعت onError
                    // وبعدها التشغيل بيكمل، والمستخدم مايصحّش يشوف «فشل» وهو بيسمع
                    handler.postDelayed({
                        val st = recitation?.state
                        val alive = st != null && !st.idle &&
                            (st.playing || (recitation?.positionMs() ?: 0L) > 0L)
                        if (!alive) {
                            Toast.makeText(
                                this@QuranReaderActivity,
                                R.string.rec_playback_failed,
                                Toast.LENGTH_SHORT
                            ).show()
                        }
                    }, 2500L)
                    paintBar()
                    return
                }
                Toast.makeText(
                    this@QuranReaderActivity,
                    R.string.rec_not_downloaded,
                    Toast.LENGTH_SHORT
                ).show()
                // SPEC: the reader asked to hear the surah, not to go hunting for a download
                // button. A surah that is not on the device is fetched, then played.
                if (error == com.gprayer.app.core.RecitationError.NOT_DOWNLOADED) {
                    downloadSurah(Prefs.quranReciter, surah) { ok ->
                        if (ok) {
                            made.play(surah, ayah, ayah)
                        } else {
                            Toast.makeText(
                                this@QuranReaderActivity,
                                R.string.listen_download_failed,
                                Toast.LENGTH_SHORT
                            ).show()
                        }
                    }
                }
                paintBar()
            }
        }
        controllerListener = listener
        made.addListener(listener)
        recitation = made
        return made
    }

    /** قايمة القراء من الشريط نفسه، والاختيار بيكمل من نفس الآية. */
    private fun chooseReciter() {
        // بند ٨٧ (من المراجعة): ٣ قراء ناقصين كانوا بيظهروا هنا بلا فلتر زي باقي الشاشات،
        // فالمستخدم يختار قارئ نص تسجيله مش كامل والتلاوة تفشل. نفس الفلتر المستخدم في
        // درج الصور (MushafReaderActivity:1939).
        val reciters = com.gprayer.app.core.QuranAudio.reciters(this).filter { it.complete }
        if (reciters.isEmpty()) return
        val names = reciters.map { com.gprayer.app.core.QuranAudio.displayName(this, it) }.toTypedArray()
        val current = reciters.indexOfFirst { it.code == Prefs.quranReciter }.coerceAtLeast(0)
        showReciterSheet(reciters, current)
    }

    /** للاختبارات: تفتح لستة القرّاء. */
    internal fun openReciterSheetForTest() = chooseReciter()

    /** للاختبارات: نفس مسار دوسة المستخدم على آية. */
    internal fun openVerseForTest(s: Int, a: Int) = openVerse(s, a)

    /** البالونة نفسها، عشان اختبار اللقطات يفتح أقسامها. */
    internal fun balloonForTest(): com.gprayer.app.ui.AyahBalloon? = verseBalloon

    private var readerPlayer: ReaderFullPlayer? = null
    private var fullTick: Runnable? = null

    /** المشغل الكبير — نفس مكوّن قارئ الصور. */
    private fun showFullPlayer() {
        // المشغل شيت على الأرض: الدرج والبالونة يتقفلوا قبل ما يطلع (خطأ ٢)
        runCatching { closePanel() }
        verseBalloon?.dismiss()
        val state = controller().state
        val p = readerPlayer ?: ReaderFullPlayer(
            this,
            palette,
            onPlayPause = { toggleRecitation(); showFullPlayer() },
            // بند ٥٦: سابق/تالي كانوا بيقفلوا على حالة متجمّدة وقت فتح المشغّل، فالضغط
            // بيتكرر على نفس الآية القديمة. بقوا يقرأوا الحالة لحظة الضغط.
            onPrev = {
                controller().jumpTo((controller().state.ayah - 1).coerceAtLeast(1))
                showFullPlayer()
            },
            onNext = {
                controller().jumpTo(controller().state.ayah + 1)
                showFullPlayer()
            },
            // بند ٥٤: الشريط كان `onSeek = {}` — بيتسحب ويرجع مكانه. بقى بيحرّك الصوت
            // جوه ملف الآية الشغالة بنسبة السحب.
            onSeek = { pct ->
                val total = controller().durationMs()
                if (total > 0L) controller().seekToMs(total * pct.toLong() / 1000L)
            },
            onSpeed = { v -> runCatching { controller().setSpeed(v) } },
            onReciter = { chooseReciter() },
            onPrevSurah = {
                val s = controller().state.surah.coerceAtLeast(1)
                if (s > 1) {
                    controller().play(s - 1, 1, com.gprayer.app.core.QuranMeta.ayahCounts[s - 2])
                    showFullPlayer()
                }
            },
            onNextSurah = {
                val s = controller().state.surah.coerceAtLeast(1)
                if (s < com.gprayer.app.core.QuranMeta.SURAH_COUNT) {
                    controller().play(s + 1, 1, com.gprayer.app.core.QuranMeta.ayahCounts[s])
                    showFullPlayer()
                }
            },
            onDownload = {
                val ok = runCatching {
                    com.gprayer.app.core.QuranAudio.downloadResult(this, Prefs.quranReciter, state.surah.coerceAtLeast(1))
                }.isSuccess
                android.widget.Toast.makeText(
                    this,
                    if (ok) getString(R.string.reader_recitation_downloaded) else getString(R.string.mushaf_download_failed_short),
                    android.widget.Toast.LENGTH_SHORT
                ).show()
            }
        ).also { readerPlayer = it }
        val (curS, curA) = if (state.surah > 0 && state.ayah > 0) state.surah to state.ayah else currentVerse()
        p.show(
            getString(R.string.balloon_header, com.gprayer.app.core.Digits.of(curA.toString()), com.gprayer.app.core.QuranMeta.name(curS)),
            controller().positionMs(),
            controller().durationMs(),
            state.playing,
            state.speed
        )
        startFullTick()
    }

    /**
     * بند ٥٥: المشغّل الكامل كان بيطلع على ٠:٠٠ ويفضل ثابت — محدش كان بيحدّث الأرقام ولا
     * الشريط. عدّاد كل ٤٠٠ مللي بيقرا الموضع والمدة من المشغّل المشترك ويحدّث الشيت،
     * وبيقف لوحده أول ما الشيت يتقفل.
     */
    private fun startFullTick() {
        fullTick?.let { handler.removeCallbacks(it) }
        val tick = object : Runnable {
            override fun run() {
                val p = readerPlayer ?: return
                if (!p.isOpen) return
                val st = controller().state
                val (s, a) = if (st.surah > 0 && st.ayah > 0) st.surah to st.ayah else currentVerse()
                p.update(
                    getString(
                        R.string.balloon_header,
                        com.gprayer.app.core.Digits.of(a.toString()),
                        com.gprayer.app.core.QuranMeta.name(s)
                    ),
                    controller().positionMs(),
                    controller().durationMs(),
                    st.playing || st.waitingForGap,
                    st.speed
                )
                handler.postDelayed(this, 400)
            }
        }
        fullTick = tick
        handler.postDelayed(tick, 300)
    }

    internal fun openFullPlayerForTest() = showFullPlayer()

    private var reciterSheet: View? = null

    private fun closeReciterSheet() {
        reciterSheet?.let { sheet -> (sheet.parent as? android.view.ViewGroup)?.removeView(sheet) }
        reciterSheet = null
    }

    /**
     * لستة القرّاء بتصميم التطبيق: كارت بحدود مدورة فوق الشاشة، صفوف كاملة العرض،
     * وعلامة صح ذهبية على القارئ المختار — بدل حوار أندرويد الافتراضي.
     */
    private fun showReciterSheet(
        reciters: List<com.gprayer.app.core.QuranAudio.Reciter>,
        current: Int
    ) {
        val root = findViewById<android.view.ViewGroup>(android.R.id.content) ?: return
        closeReciterSheet()
        val scrim = android.widget.FrameLayout(this).apply {
            setBackgroundColor(0xB3000000.toInt())
            isClickable = true
            setOnClickListener { closeReciterSheet() }
        }
        val card = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            background = android.graphics.drawable.GradientDrawable().apply {
                cornerRadius = dp(18f).toFloat()
                setColor(palette.card)
                setStroke(Math.max(1, dp(1f)), palette.stroke)
            }
            setPadding(0, dp(8f), 0, dp(10f))
        }
        card.addView(TextView(this).apply {
            text = getString(R.string.reader_choose_reciter)
            textSize = 14.5f
            setTextColor(palette.gold)
            setPadding(dp(16f), dp(12f), dp(16f), dp(10f))
            Fonts.body(this, this@QuranReaderActivity, isBold = true)
        })
        // SPEC (محمد، ٢٩ ديسمبر): «حط في البداية بحث في نفس صندوق أسمائهم» — صندوق فوق
        // القايمة، بيفلتر وهو بيتكتب، عربي أو لاتيني، وفي نفس الشاشة.
        val search = android.widget.EditText(this).apply {
            hint = getString(R.string.reciter_search_hint)
            textSize = 14f
            setTextColor(palette.text)
            setHintTextColor(palette.muted)
            setSingleLine(true)
            setPadding(dp(12f), dp(8f), dp(12f), dp(8f))
            background = android.graphics.drawable.GradientDrawable().apply {
                cornerRadius = dp(12f).toFloat()
                setColor(palette.bgDeep)
                setStroke(Math.max(1, dp(1f)), palette.stroke)
            }
        }
        card.addView(search, LinearLayout.LayoutParams(
            android.view.ViewGroup.LayoutParams.MATCH_PARENT,
            android.view.ViewGroup.LayoutParams.WRAP_CONTENT
        ).apply {
            marginStart = dp(12f); marginEnd = dp(12f); bottomMargin = dp(8f)
        })
        val list = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        val emptyLine = TextView(this).apply {
            text = getString(R.string.reciter_search_empty)
            textSize = 13f
            setTextColor(palette.muted)
            setPadding(dp(16f), dp(16f), dp(16f), dp(16f))
            visibility = View.GONE
        }
        card.addView(emptyLine)
        fun render(query: String) {
            list.removeAllViews()
            val q = query.trim()
            var shown = 0
            reciters.forEachIndexed { i, reciter ->
                if (q.isNotEmpty()) {
                    val name = com.gprayer.app.core.QuranAudio.displayName(this@QuranReaderActivity, reciter)
                    val hay = (name + " " + reciter.arabic + " " + reciter.latin).lowercase()
                    if (!hay.contains(q.lowercase())) return@forEachIndexed
                }
                shown++
                addReciterRow(list, reciters, i, current)
            }
            emptyLine.visibility = if (shown == 0) View.VISIBLE else View.GONE
        }
        search.addTextChangedListener(object : android.text.TextWatcher {
            override fun afterTextChanged(t: android.text.Editable?) = render(t?.toString() ?: "")
            override fun beforeTextChanged(t: CharSequence?, a: Int, b: Int, c: Int) {}
            override fun onTextChanged(t: CharSequence?, a: Int, b: Int, c: Int) {}
        })
        render("")
        // بند ح (٣١ ديسمبر): مساحة سفلية للقايمة — آخر اسم قارئ كان بيتقص عند حد الكارت.
        card.addView(android.widget.ScrollView(this).apply {
            clipToPadding = false
            setPadding(0, 0, 0, dp(18f))
            addView(list)
        }, LinearLayout.LayoutParams(
            android.view.ViewGroup.LayoutParams.MATCH_PARENT, dp(340f)
        ))
        scrim.addView(card, android.widget.FrameLayout.LayoutParams(
            android.view.ViewGroup.LayoutParams.MATCH_PARENT,
            android.view.ViewGroup.LayoutParams.WRAP_CONTENT
        ).apply {
            gravity = Gravity.CENTER
            marginStart = dp(20f)
            marginEnd = dp(20f)
        })
        root.addView(scrim, android.view.ViewGroup.LayoutParams(
            android.view.ViewGroup.LayoutParams.MATCH_PARENT,
            android.view.ViewGroup.LayoutParams.MATCH_PARENT
        ))
        reciterSheet = scrim
    }

    /** صف قارئ واحد في القايمة — بيتنادى من الفلتر ومن الرسم الأول. */
    private fun addReciterRow(
        list: LinearLayout,
        reciters: List<com.gprayer.app.core.QuranAudio.Reciter>,
        i: Int,
        current: Int
    ) {
        val reciter = reciters[i]
        run {
            val row = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                minimumHeight = dp(52f)
                setPadding(dp(16f), dp(10f), dp(16f), dp(10f))
                isClickable = true
            }
            row.addView(TextView(this@QuranReaderActivity).apply {
                text = com.gprayer.app.core.QuranAudio.displayName(this@QuranReaderActivity, reciter)
                textSize = 14f
                setTextColor(if (i == current) palette.gold else palette.text)
                Fonts.body(this, this@QuranReaderActivity, i == current)
            }, LinearLayout.LayoutParams(
                android.view.ViewGroup.LayoutParams.WRAP_CONTENT,
                android.view.ViewGroup.LayoutParams.WRAP_CONTENT
            ))
            if (i == current) {
                row.addView(TextView(this@QuranReaderActivity).apply {
                    text = "\u2713"
                    textSize = 16f
                    setTextColor(palette.gold)
                }, LinearLayout.LayoutParams(
                    android.view.ViewGroup.LayoutParams.WRAP_CONTENT,
                    android.view.ViewGroup.LayoutParams.WRAP_CONTENT
                ).apply { marginStart = dp(10f) })
            }
            row.setOnClickListener {
                closeReciterSheet()
                applyReciter(reciters, i)
            }
            list.addView(row, LinearLayout.LayoutParams(
                android.view.ViewGroup.LayoutParams.MATCH_PARENT,
                android.view.ViewGroup.LayoutParams.WRAP_CONTENT
            ))
        }
    }

    private fun applyReciter(
        reciters: List<com.gprayer.app.core.QuranAudio.Reciter>,
        which: Int
    ) {
        run {
            if (true) {
                val picked = reciters[which]
                if (picked.code == Prefs.quranReciter) return
                Prefs.quranReciter = picked.code
                com.gprayer.app.core.AyahTimeline.forget()
                val state = recitation?.state
                val (s, a) = if (state != null && state.surah > 0 && state.ayah > 0) {
                    state.surah to state.ayah
                } else {
                    currentVerse()
                }
                recitation?.stop()
                stopAutoScroll()
                finishedVerse = null
                silentRetryKey = null
                val total = com.gprayer.app.core.QuranMeta.ayahCounts[s - 1]
                val timed = com.gprayer.app.core.AyahTimeline.isTimed(this, picked.code, s)
                val downloaded = com.gprayer.app.core.AudioLibrary.isReady(this, picked.code, s)
                // قارئ مالوش توقيتات وسورته على الشبكة: الصوت مش ممكن يبدأ غير من أول السورة،
                // فنقولها للمستخدم بدل ما يبدأ من الأول والتظليل يقول آية تانية
                if (!timed && !downloaded && a > 1) {
                    Toast.makeText(
                        this@QuranReaderActivity,
                        R.string.rec_switch_no_timings,
                        Toast.LENGTH_LONG
                    ).show()
                    lastTo = total
                    recitation?.play(s, 1, total)
                } else {
                    lastTo = total
                    recitation?.play(s, a, lastTo)
                }
                paintBar()
            }
        }
    }

    private fun toggleRecitation() {
        val state = controller().state
        if (state.playing) {
            controller().pause()
        } else if (!state.idle) {
            controller().resume()
        } else {
            // من الآية اللي واقف عليها لآخر السورة: play(s, a, a) كان بيشغّل آية واحدة بس
            // فالسطر والتظليل كانوا بيقفوا على نفس الآية للأبد
            // اللي في الشريط هو اللي بيتشغّل — لا يوجد مصدر تاني للموضع
            val (s, a) = if (barSurah in 1..QuranMeta.SURAH_COUNT && barAyah > 0) {
                barSurah to barAyah
            } else {
                currentVerse()
            }
            finishedVerse = null
            silentRetryKey = null
            stopAutoScroll()
            lastTo = com.gprayer.app.core.QuranMeta.ayahCounts[s - 1]
            controller().play(s, a, lastTo)
        }
        paintBar()
    }

    /** نبضة قصيرة: السطر والتقدّم بيتحدّثوا من المشغّل كل نص ثانية وهو شغال. */
    private fun startBarTicker() {
        if (barTicker != null) return
        barTicker = object : Runnable {
            override fun run() {
                val state = recitation?.state
                if (state != null && !state.idle) {
                    paintBar()
                    handler.postDelayed(this, 500L)
                } else {
                    barTicker = null
                    paintBar()
                }
            }
        }
        handler.postDelayed(barTicker!!, 500L)
    }

    private fun clockOf(ms: Long): String = com.gprayer.app.core.Formats.clock(ms)

    private fun paintBar() {
        if (!::recitationBar.isInitialized) return
        val state = recitation?.state
        // «الآية اللي بتتقرأ دلوقتي» مش أول آية في الصفحة: السطر يتبع المشغّل وهو شغال،
        // وأول ما يقف يرجع لآية المكان اللي المستخدم واقف عليه
        val finished = if (state == null || state.idle) finishedVerse else null
        val (surahNumber, ayahNumber) = when {
            state != null && !state.idle && state.ayah > 0 ->
                (state.surah.takeIf { it > 0 } ?: currentVerse().first) to state.ayah
            finished != null -> finished
            else -> currentVerse()
        }
        barSurah = surahNumber
        barAyah = ayahNumber
        val surahName = QuranMeta.name(surahNumber)
        findViewById<TextView>(R.id.barText).text = getString(
            R.string.reader_bar_verse,
            surahName,
            Digits.of(ayahNumber)
        )
        // «٠:٢٣ / ٤:١٠» من المشغّل نفسه — الوقت هو اللي يثبت إن الـlistener بيتنادى
        val position = recitation?.positionMs() ?: 0L
        val duration = recitation?.durationMs() ?: 0L
        // شريط تقدّم نسبة للآية من السورة (أو الزمن لو المدة معروفة)
        findViewById<android.widget.ProgressBar>(R.id.barProgress)?.progress = if (finished != null) {
            1000
        } else if (duration > 0) {
            ((recitation?.positionMs() ?: 0L) * 1000 / duration).toInt().coerceIn(0, 1000)
        } else {
            (ayahNumber * 1000 / com.gprayer.app.core.QuranMeta.ayahCounts[surahNumber.coerceIn(1, 114) - 1])
                .coerceIn(0, 1000)
        }
        findViewById<TextView>(R.id.barTime).text = if (duration > 0) {
            getString(
                R.string.reader_bar_time,
                com.gprayer.app.core.Digits.of(clockOf(position)),
                com.gprayer.app.core.Digits.of(clockOf(duration))
            )
        } else {
            getString(R.string.reader_bar_reciter, com.gprayer.app.core.QuranAudio.displayName(this, com.gprayer.app.core.QuranAudio.current(this)))
        }
        val speed = state?.speed ?: 1f
        // SPEC: design v19 — the badge reads «١×» or «١٫٢٥×», never a percentage.
        findViewById<TextView>(R.id.barSpeed).text = speedLabel(speed)
        findViewById<ImageButton>(R.id.barPlay).apply {
            setImageResource(
                if (state?.playing == true) R.drawable.ds_pause else R.drawable.ds_play
            )
            // TalkBack: الزر وهو شغال لازم يقول «إيقاف مؤقت»، مش «تشغيل»
            contentDescription = getString(
                if (state?.playing == true) R.string.rec_pause else R.string.rec_play
            )
        }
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
            bar.layoutParams = (bar.layoutParams as android.widget.FrameLayout.LayoutParams).apply {
                this.width = width.coerceIn(0, track.width)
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

    /** The verse the reader is looking at: the tapped one, or the page's first verse. */
    internal fun currentVerse(): Pair<Int, Int> {
        val page = currentPage.coerceIn(1, QuranPages.PAGE_COUNT)
        if (pageMode) {
            val first = firstVerseOf(page)
            if (first != null) return first
        }
        return verseSurah.coerceAtLeast(1) to verseAyah.coerceAtLeast(1)
    }

    internal fun goToVerse(surahNumber: Int, ayahNumber: Int) {
        val target = QuranPages.pageOf(this, surahNumber, ayahNumber)
        currentPage = target.coerceIn(1, QuranPages.PAGE_COUNT)
        verseSurah = surahNumber
        verseAyah = ayahNumber
        pager.setCurrentItem(positionOfPage(currentPage).coerceIn(0, pagerCount() - 1), true)
        updateStatus()
        paintBar()
    }

    /**
     * SPEC: one list, every language, with its size. What is inside the app can be chosen; what
     * is not says so instead of quietly showing another language's words. The globe and the
     * reading settings both open this same list.
     */
    internal fun showTranslationPicker() {
        val all = com.gprayer.app.core.TranslationRepository.index(this)
        // بند ٤٣ (3.0.0): قائمة الترجمات بعددها وحجمها وحالة كل واحدة (مدمج/محتاج تحميل)،
        // والمختارة عليها علامة. الحجم الكلي محسوب من الفهرس نفسه، مش رقم مكتوب في الكود.
        val totalBytes = all.sumOf { it.sizeBytes }
        val density = resources.displayMetrics.density
        fun px(value: Float) = (value * density + 0.5f).toInt()

        val column = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(px(14f), px(6f), px(14f), px(6f))
        }
        column.addView(TextView(this).apply {
            text = com.gprayer.app.core.Digits.of(all.size.toString()) + " " +
                getString(R.string.translations_count) + " · " +
                com.gprayer.app.core.Storage.sizeText(this@QuranReaderActivity, totalBytes)
            textSize = 12f
            setTextColor(palette.muted)
            gravity = Gravity.START
            setPadding(0, 0, 0, px(6f))
            Fonts.body(this, this@QuranReaderActivity, isBold = true)
        })

        val dialog = android.app.AlertDialog.Builder(this)
            .setTitle(R.string.sheet_setting_translation)
            .setView(android.widget.ScrollView(this).apply { addView(column) })
            .setNegativeButton(R.string.close) { _, _ -> }
            .create()

        val current = Prefs.translationLanguage
        all.forEach { info ->
            val picked = info.code == current
            val row = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                setPadding(px(4f), px(11f), px(4f), px(11f))
                isClickable = true
                setOnClickListener {
                    if (info.bundled) {
                        com.gprayer.app.core.TranslationRepository.select(this@QuranReaderActivity, info.code)
                        Prefs.translationOn = true
                        Prefs.translationPrimary = info.code == com.gprayer.app.core.LocaleHelper.tag()
                        reloadPage()
                        dialog.dismiss()
                    } else {
                        android.widget.Toast.makeText(
                            this@QuranReaderActivity,
                            getString(R.string.translation_not_bundled, info.nameAr),
                            android.widget.Toast.LENGTH_LONG
                        ).show()
                    }
                }
            }
            row.addView(TextView(this).apply {
                text = (if (picked) "\u2713  " else "") + info.nameAr
                textSize = 14.5f
                setTextColor(if (picked) palette.gold else palette.text)
                gravity = Gravity.START or Gravity.CENTER_VERTICAL
                Fonts.body(this, this@QuranReaderActivity, isBold = picked)
            }, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
            row.addView(TextView(this).apply {
                text = if (info.bundled) {
                    getString(R.string.translations_bundled) + " · " +
                        com.gprayer.app.core.Storage.sizeText(this@QuranReaderActivity, info.sizeBytes)
                } else {
                    getString(R.string.translations_download) + " · " +
                        com.gprayer.app.core.Storage.sizeText(this@QuranReaderActivity, info.sizeBytes)
                }
                textSize = 11.5f
                setTextColor(palette.muted)
                gravity = Gravity.LEFT or Gravity.CENTER_VERTICAL
                Fonts.body(this, this@QuranReaderActivity)
            })
            column.addView(row)
            column.addView(View(this).apply { setBackgroundColor(palette.divider) },
                LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, Math.max(1, px(0.6f))))
        }
        dialog.show()
    }

    /** How long between steps: level 10 is fast, level 1 is a slow read. */
    /**
     * قرار محمد (٢٨ ديسمبر): السلايدر بيتكلم بلغة المستخدم — «الصفحة في كام ثانية» — مش
     * بمستوى مجهول. الدرجة ١ = ٩٠ ثانية للصفحة (أبطأ)، والدرجة ١٠ = ١٨ ثانية (أسرع)،
     * بخطوة ٨ ثواني بين كل درجة.
     */
    // قرار محمد (٢٨ ديسمبر، المعدّل): الوحدة دقايق للصفحة — من ١ لـ١٠ دقايق، مفيش ثواني
    // في الواجهة ولا في الحساب.
    private fun pageSeconds(): Int = Prefs.quranAutoScrollSeconds

    /**
     * «التمرير»: نافذة من البالونة — تمرير متصل شغال/واقف، وسرعة من ١ لـ١٠، وزر بدء/إيقاف.
     * نفس إعدادات التمرير اللي كانت في الدرج، بس من مكانها الجديد (قرار محمد، ٢ يناير).
     */
    private fun showScrollSheet() {
        val box = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(20f), dp(12f), dp(20f), dp(4f))
        }
        val state = TextView(this).apply {
            textSize = 13f
            setTextColor(palette.muted)
            text = getString(
                R.string.balloon_scroll_state,
                getString(if (autoScrollOn) R.string.on else R.string.off),
                com.gprayer.app.core.Digits.of(Prefs.quranAutoScroll.coerceIn(1, 10).toString())
            )
            setPadding(0, 0, 0, dp(10f))
            Fonts.body(this, this@QuranReaderActivity)
        }
        box.addView(state)
        val speeds = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            weightSum = 10f
        }
        val chips = ArrayList<TextView>()
        for (level in 1..10) {
            val chip = TextView(this).apply {
                text = com.gprayer.app.core.Digits.of(level.toString())
                textSize = 14f
                gravity = Gravity.CENTER
                setPadding(0, dp(10f), 0, dp(10f))
                isClickable = true
                setOnClickListener {
                    Prefs.quranAutoScroll = level
                    if (autoScrollOn) {
                        stopAutoScroll()
                        startAutoScroll()
                    }
                    state.text = getString(
                        R.string.balloon_scroll_state,
                        getString(if (autoScrollOn) R.string.on else R.string.off),
                        com.gprayer.app.core.Digits.of(level.toString())
                    )
                    paintSpeedChip()
                }
            }
            chips.add(chip)
            speeds.addView(chip, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        }
        box.addView(speeds)
        fun paintChips() {
            val chosen = Prefs.quranAutoScroll.coerceIn(1, 10)
            chips.forEachIndexed { index, chip ->
                val on = index + 1 == chosen
                chip.setTextColor(if (on) palette.bg else palette.text)
                chip.background = com.gprayer.app.ui.Ui.rounded(
                    this@QuranReaderActivity, if (on) palette.gold else palette.card, 10f, palette.stroke
                )
            }
        }
        paintChips()

        androidx.appcompat.app.AlertDialog.Builder(this)
            .setTitle(R.string.balloon_scroll)
            .setView(box)
            .setPositiveButton(if (autoScrollOn) R.string.balloon_scroll_stop else R.string.balloon_scroll_start) { _, _ ->
                if (autoScrollOn) stopAutoScroll() else startAutoScroll()
                paintSpeedChip()
            }
            .setNegativeButton(R.string.close, null)
            .show()
        paintChips()
    }

    /** عدد نبضات التمرير في الصفحة الواحدة؛ بيها بنحوّل دقايق الصفحة لمدة النبضة. */
    private val autoScrollStepsPerPage = 12

    /**
     * قرار محمد (٢٨ ديسمبر، النهائي): **مفيش شريط سرعات**. اختيار مدة بسيط من ١ لـ١٠ دقايق،
     * والمستخدم يختار، والصفحة بتتقلب كل المدة دي. الاختيار بيتحفظ في الإعدادات.
     */
    /** زر السرعة الظاهر في القارئ: بيعرض ثواني الصفحة الحالية ويفتح الخمس سرعات. */
    private var speedChip: View? = null

    private fun showSpeedChip() {
        val chip = speedChip ?: run {
            val view = TextView(this).apply {
                textSize = 12f
                setTextColor(palette.gold)
                setBackgroundResource(R.drawable.chip_bg)
                setPadding(dp(12f), dp(6f), dp(12f), dp(6f))
                isClickable = true
                setOnClickListener {
                    if (autoScrollOn) stopAutoScroll() else startAutoScroll()
                    paintSpeedChip()
                }
                setOnLongClickListener {
                    showSpeedChooser()
                    true
                }
            }
            val params = FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            ).apply {
                gravity = Gravity.BOTTOM or Gravity.START
                bottomMargin = dp(120f)
                marginStart = dp(12f)
            }
            findViewById<ViewGroup>(R.id.readerRoot).addView(view, params)
            speedChip = view
            view
        }
        chip.visibility = View.VISIBLE
        paintSpeedChip()
    }

    /** مفيش زرار عائم: التحكم من الدرج بس — الدالة بتحدّث صف الدرج لو موجود. */
    private fun paintSpeedChip() {
        // الحالة ظاهرة في الصف نفسه: السرعة + شغال/واقف
        speedRowLabel?.text = getString(
            R.string.auto_scroll_page_seconds,
            com.gprayer.app.core.Digits.of(pageSeconds().toString())
        ) + " · " + getString(if (autoScrollOn) R.string.on else R.string.off)
        // عدّاد السرعة: الرقم الحالي بين − و+، والطرفان بيبهتوا عند الحد
        val level = Prefs.quranAutoScroll.coerceIn(1, 10)
        speedLevelLabel?.text = getString(
            R.string.mushaf_speed,
            com.gprayer.app.core.Digits.of(level.toString())
        )
        speedMinus?.alpha = if (level > 1) 1f else 0.35f
        speedPlus?.alpha = if (level < 10) 1f else 0.35f
        // «إيقاف» ظاهر طول ما التمرير شغال، و«تشغيل» لما يكون واقف — الحالة من الصف نفسه
        speedToggleChip?.let { chip ->
            chip.text = getString(if (autoScrollOn) R.string.scroll_off else R.string.reader_action_play)
            chip.setTextColor(if (autoScrollOn) palette.gold else palette.text)
            chip.alpha = 1f
        }
    }

    /** صف «التمرير التلقائي» وعدّاد السرعة (١..١٠) جوه الدرج (وضع النص). */
    private var speedRowLabel: TextView? = null
    private var speedLevelLabel: TextView? = null
    private var speedMinus: TextView? = null
    private var speedPlus: TextView? = null
    private var speedToggleChip: TextView? = null

    private fun addAutoScrollToDrawer(host: android.view.ViewGroup) {
        if (host.findViewWithTag<View>("auto_scroll_rows") != null) return
        val wrap = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            tag = "auto_scroll_rows"
            setPadding(dp(14f), dp(10f), dp(14f), dp(6f))
        }
        val title = TextView(this).apply {
            text = getString(R.string.auto_scroll_title)
            textSize = 13.5f
            setTextColor(palette.text)
            Fonts.body(this, this@QuranReaderActivity, true)
        }
        val label = TextView(this).apply {
            textSize = 12f
            setTextColor(palette.muted)
            setPadding(0, dp(2f), 0, dp(8f))
        }
        speedRowLabel = label
        paintSpeedChip()
        wrap.addView(title)
        wrap.addView(label)
        val chips = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        // شريحة «إيقاف/تشغيل» في نفس الصف: الصف كان بيشغّل بس، ومحمد لازم يوقف من الدرج
        val toggle = TextView(this).apply {
            text = getString(if (autoScrollOn) R.string.scroll_off else R.string.reader_action_play)
            textSize = 12f
            setTextColor(if (autoScrollOn) palette.gold else palette.text)
            setBackgroundResource(R.drawable.chip_bg)
            setPadding(dp(10f), dp(6f), dp(10f), dp(6f))
            isClickable = true
            setOnClickListener {
                if (autoScrollOn) stopAutoScroll() else startAutoScroll()
                paintSpeedChip()
            }
        }
        speedToggleChip = toggle
        chips.addView(toggle, LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.WRAP_CONTENT,
            ViewGroup.LayoutParams.WRAP_CONTENT
        ).apply { marginEnd = dp(10f) })
        // قرار محمد (٢٦ ديسمبر): السرعة ١..١٠ — عدّاد بضغطتين بدل عشرة شرائح.
        fun step(delta: Int) {
            Prefs.quranAutoScroll = (Prefs.quranAutoScroll + delta).coerceIn(1, 10)
            if (!autoScrollOn) startAutoScroll()
            paintSpeedChip()
        }
        val minus = TextView(this).apply {
            text = "\u2212"
            textSize = 16f
            setTextColor(palette.text)
            setBackgroundResource(R.drawable.chip_bg)
            setPadding(dp(12f), dp(4f), dp(12f), dp(4f))
            isClickable = true
            setOnClickListener { step(-1) }
        }
        val levelLabel = TextView(this).apply {
            textSize = 13f
            setTextColor(palette.gold)
            gravity = android.view.Gravity.CENTER
            setPadding(dp(8f), 0, dp(8f), 0)
        }
        val plus = TextView(this).apply {
            text = "+"
            textSize = 16f
            setTextColor(palette.text)
            setBackgroundResource(R.drawable.chip_bg)
            setPadding(dp(12f), dp(4f), dp(12f), dp(4f))
            isClickable = true
            setOnClickListener { step(1) }
        }
        speedMinus = minus
        speedLevelLabel = levelLabel
        speedPlus = plus
        chips.addView(minus, LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT
        ).apply { marginEnd = dp(6f) })
        chips.addView(levelLabel, LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT
        ))
        chips.addView(plus, LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT
        ).apply { marginStart = dp(6f) })
        paintSpeedChip()
        wrap.addView(chips)
        host.addView(wrap, LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT,
            ViewGroup.LayoutParams.WRAP_CONTENT
        ))
    }

    private fun showSpeedChooser() {
        val seconds = com.gprayer.app.core.Prefs.AUTO_SCROLL_SECONDS.map { it to getString(
            R.string.auto_scroll_page_seconds,
            com.gprayer.app.core.Digits.of(it.toString())
        ) }
        val labels = seconds.map { it.second }.toTypedArray()
        val checked = (Prefs.quranAutoScroll.coerceIn(1, 10)) - 1
        val dialog = androidx.appcompat.app.AlertDialog.Builder(this)
            .setTitle(R.string.auto_scroll_title)
            .setSingleChoiceItems(labels, checked) { d, which ->
                Prefs.quranAutoScroll = which + 1
                // بند ١٩ (مراجعة ٢ يناير): الشرط ده كان مكتوب مرتين بـpostDelayed مختلفين،
                // والتاني بيلغي الأول في كل مرة. بلوك واحد بالمدة الصح.
                if (autoScrollOn) {
                    handler.removeCallbacks(autoTick)
                    handler.postDelayed(autoTick, intervalMs())
                }
                paintSpeedChip()
                d.dismiss()
            }
            .setNegativeButton(R.string.close, null)
            .create()
        dialog.show()
    }

    /**
     * قرار محمد (٢٨ ديسمبر): السرعة بالدقايق لكل صفحة. في وضع الصفحات الصفحة تتقلب مرة كل
     * المدة المختارة (وإلا كانت بتتقلب كل ٢٥ ثانية وده مش اللي المستخدم اختاره)، وفي
     * التمرير المتصل/القراءة الكبيرة الحركة بتتقسّم على ١٢ خطوة عشان تبان سلسة.
     */
    private fun intervalMs(): Long = TICK_MS

    internal fun isAutoScrolling(): Boolean = autoScrollOn

    internal fun toggleAutoScroll() {
        autoScrollOn = !autoScrollOn
        paintSpeedChip()
        handler.removeCallbacks(autoTick)
        if (autoScrollOn) {
            handler.postDelayed(autoTick, intervalMs())
            // من غير علامة ظاهرة المستخدم مش بيعرف إن التمرير اشتغل ولا لأ — خصوصًا إن أول
            // حركة بتحصل بعد المدة المختارة. الإشعار ده بيقول السرعة الحالية.
            android.widget.Toast.makeText(
                this,
                getString(R.string.settings_autoscroll_on, com.gprayer.app.core.Digits.of(pageSeconds().toString())),
                android.widget.Toast.LENGTH_SHORT
            ).show()
        }
    }

    /** Starts the reading that moves by itself, from the speed the reader chose. */
    internal fun startAutoScroll() {
        if (autoScrollOn) return
        autoScrollOn = true
        // الشاشة تفضل صاحية طول ما التمرير شغال (SPEC محمد)
        window.addFlags(android.view.WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        lastPageTurnAt = android.os.SystemClock.elapsedRealtime()
        hideResumeChip()
        paintSpeedChip()
        handler.removeCallbacks(autoTick)
        handler.postDelayed(autoTick, TICK_MS)
    }

    /** زر «كمّل»: يرجع من نفس المكان بالظبط لأن الموضع ما اتغيّرش، بس الحركة اتوقفت. */
    private var resumeChip: View? = null

    private fun showResumeChip() {
        val chip = resumeChip ?: run {
            val view = TextView(this).apply {
                text = getString(R.string.continue_yes)
                textSize = 13f
                setTextColor(palette.gold)
                setBackgroundResource(R.drawable.chip_bg)
                setPadding(dp(16f), dp(8f), dp(16f), dp(8f))
                isClickable = true
                setOnClickListener { startAutoScroll() }
            }
            val params = FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            ).apply {
                gravity = Gravity.BOTTOM or Gravity.CENTER_HORIZONTAL
                bottomMargin = dp(120f)
            }
            findViewById<ViewGroup>(R.id.readerRoot).addView(view, params)
            resumeChip = view
            view
        }
        chip.visibility = View.VISIBLE
    }

    private fun hideResumeChip() {
        resumeChip?.visibility = View.GONE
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

    internal fun stopAutoScroll() {
        if (!autoScrollOn) return
        autoScrollOn = false
        handler.removeCallbacks(autoTick)
        window.clearFlags(android.view.WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        // التوقف بلمسة المستخدم: زر «كمّل» يبان، والموضع زي ما هو.
        showResumeChip()
        paintSpeedChip()
    }

    /**
     * خطوة التمرير: سرعة ثابتة بالبكسل، محسوبة من ثواني الصفحة على ارتفاع الشاشة، عشان الحركة
     * تبقى سلسة بنفس الإحساس على أي جهاز. والتمرير المستمر بيكمّل على الصفحة اللي بعدها
     * من غير وقفة لأن الشيت كله سكرول واحد.
     */
    private fun step() {
        val px = (resources.displayMetrics.heightPixels * TICK_MS / (pageSeconds() * 1000L))
            .coerceAtLeast(1L).toInt()
        if (Prefs.quranLargeReading) {
            val sheet = largeReading
            if (sheet == null) {
                stopAutoScroll()
                return
            }
            val max = (sheet.getChildAt(0)?.height ?: 0) - sheet.height
            if (sheet.scrollY >= max) {
                stopAutoScroll()
                return
            }
            sheet.scrollBy(0, px)
            return
        }
        if (Prefs.quranContinuous) {
            val column = findViewById<LinearLayout>(R.id.pageColumn)
            val max = column.height - pageList.height
            if (pageList.scrollY >= max) {
                // آخر الشيت: لو فيه صفحات بعدها بنمدّها، وإلا التمرير يقف عند آخر المصحف.
                val last = (column.getChildAt(column.childCount - 1)?.tag as? String)
                    ?.removePrefix("cont_")?.toIntOrNull()
                if (last != null && last < QuranPages.PAGE_COUNT) {
                    val to = (last + CONTINUOUS_WINDOW).coerceAtMost(QuranPages.PAGE_COUNT)
                    addContinuousPages(column, last + 1, to)
                } else {
                    stopAutoScroll()
                    return
                }
            }
            pageList.scrollBy(0, px)
        } else {
            // عيب محمد (٢٩ ديسمبر): في وضع الصفحات كانت النبضة (٥٠ms) بتقلب صفحة، فالتمرير
            // بقى «سرعة جبارة بتقلب صفحات». الصفحة تتقلب مرة كل الثواني المختارة بالظبط.
            val now = android.os.SystemClock.elapsedRealtime()
            if (now - lastPageTurnAt < pageSeconds() * 1000L) return
            lastPageTurnAt = now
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
        val large = Prefs.quranLargeReading
        if (large) {
            val view = largeReadingView()
            pageList.visibility = View.GONE
            pager.visibility = View.GONE
            view.visibility = View.VISIBLE
            largeControls?.visibility = View.VISIBLE
            return
        }
        largeReading?.visibility = View.GONE
        largeControls?.visibility = View.GONE
        val continuous = Prefs.quranContinuous
        pageList.visibility = if (continuous) View.VISIBLE else View.GONE
        pager.visibility = if (continuous) View.GONE else View.VISIBLE
        if (continuous) fillContinuous(currentPage)
    }

    private var largeReading: android.widget.ScrollView? = null

    /** Leaves the large reading mode for the mushaf page, without leaving the reader. */
    internal fun leaveLargeReading() {
        Prefs.quranLargeReading = false
        largeReading?.visibility = View.GONE
        largeControls?.visibility = View.GONE
        reloadPage()
    }
    private var largeControls: View? = null
    private var largeReadingSurah = 0

    /**
     * SPEC: the large reading mode. The verses of the surah the reader is in, one under the other,
     * set large, in an ordinary scroll - no page edges, no zoom. A tap on a verse opens its
     * actions, the same tap the page gives.
     */
    private fun largeReadingView(): android.widget.ScrollView {
        val surahNumber = QuranPages.surahOfPage(this, currentPage)
        val existing = largeReading
        if (existing != null && largeReadingSurah == surahNumber &&
            existing.getTag(R.id.readerRoot) == Prefs.quranLargeSize
        ) {
            return existing
        }

        val readerRoot = findViewById<ViewGroup>(R.id.readerRoot)
        // One sheet only: a second one left on the screen drew every verse twice.
        for (index in readerRoot.childCount - 1 downTo 0) {
            val child = readerRoot.getChildAt(index)
            if (child is android.widget.ScrollView && child !== existing && child.getTag(R.id.readerRoot) != null) {
                readerRoot.removeViewAt(index)
            }
        }
        val scroll = existing ?: android.widget.ScrollView(this).apply {
            layoutParams = android.widget.FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT
            )
            setPadding(0, dp(44f), 0, 0)
            isFillViewport = true
            readerRoot.addView(this)
            largeReading = this
        }
        scroll.setTag(R.id.readerRoot, Prefs.quranLargeSize)
        scroll.removeAllViews()
        largeReadingSurah = surahNumber
        // SPEC: the text fills the sheet - a small calculated margin, not a block in the middle
        val column = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(14f), dp(6f), dp(14f), dp(88f))
        }
        // SPEC: the type size comes from the screen's own width until the reader chooses one
        val widthDp = resources.displayMetrics.widthPixels / resources.displayMetrics.density
        val autoSize = (widthDp * 0.062f).coerceIn(20f, 34f).toInt()
        val typeSize = if (Prefs.quranLargeSizeSet) Prefs.quranLargeSize else autoSize
        val verses = try {
            QuranDisplay.surah(this, surahNumber)
        } catch (e: Exception) {
            emptyList()
        }
        verses.forEachIndexed { index, raw ->
            val ayahNumber = index + 1
            val text = QuranDisplay.stripBasmala(this, surahNumber, ayahNumber, raw)
            column.addView(TextView(this).apply {
                // SPEC: the verse says which verse it is - the number in gold at its end, the
                // same number the page's rosette carries.
                this.text = android.text.SpannableStringBuilder(text).apply {
                    append(" ")
                    val start = length
                    append("\u06DD")
                    append(Digits.of(ayahNumber))
                    setSpan(
                        android.text.style.ForegroundColorSpan(palette.gold),
                        start, length, android.text.Spanned.SPAN_EXCLUSIVE_EXCLUSIVE
                    )
                }
                // SPEC: the large mode is for a reader with weak eyesight. The size is the
                // reader's to set, in sp, so the system's own font size scales it too, and the
                // verses are spaced so the eye can find where one ends and the next begins.
                setTextSize(android.util.TypedValue.COMPLEX_UNIT_SP, typeSize.toFloat())
                setTextColor(palette.text)
                typeface = Fonts.mushaf(this@QuranReaderActivity)
                setLineSpacing(dp(6f).toFloat(), 1.45f)
                setPadding(0, dp(20f), 0, dp(20f))
                textDirection = View.TEXT_DIRECTION_RTL
                // SPEC: the lines are justified to both edges, the way the printed page sets them
                if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.O) {
                    justificationMode = android.graphics.text.LineBreaker.JUSTIFICATION_MODE_INTER_WORD
                }
                gravity = android.view.Gravity.START or android.view.Gravity.CENTER_VERTICAL
                layoutParams = LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT
                )
                setOnClickListener { openVerse(surahNumber, ayahNumber) }
            })
        }
        scroll.addView(column)

        // The size control lives in the mode itself: two large targets at the foot of the page.
        val controls = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = android.view.Gravity.CENTER
            setBackgroundColor(palette.card)
            setPadding(dp(8f), dp(6f), dp(8f), dp(6f))
            layoutParams = android.widget.FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT,
                android.view.Gravity.BOTTOM
            )
        }
        fun sizeButton(label: String, delta: Int) = TextView(this).apply {
            text = label
            textSize = 22f
            setTextColor(palette.gold)
            setPadding(dp(24f), dp(10f), dp(24f), dp(10f))
            isClickable = true
            setOnClickListener {
                Prefs.quranLargeSize = typeSize + delta
                Prefs.quranLargeSizeSet = true
                applyReadingMode()
            }
        }
        controls.addView(TextView(this).apply {
            text = getString(R.string.close)
            textSize = 15f
            setTextColor(palette.text)
            setPadding(dp(18f), dp(10f), dp(18f), dp(10f))
            isClickable = true
            setOnClickListener { leaveLargeReading() }
        })
        controls.addView(sizeButton(getString(R.string.font_minus), -2))
        controls.addView(TextView(this).apply {
            text = getString(R.string.size_large)
            textSize = 13f
            setTextColor(palette.muted)
            setPadding(dp(10f), 0, dp(10f), 0)
        })
        controls.addView(sizeButton(getString(R.string.font_plus), 2))
        if (largeControls == null) {
            controls.tag = "large_controls"
            readerRoot.addView(controls)
            largeControls = controls
        }

        scroll.post {
            val target = column.getChildAt((currentAyah - 1).coerceIn(0, (column.childCount - 1).coerceAtLeast(0)))
            if (target != null) scroll.scrollTo(0, (target.top - dp(20f)).coerceAtLeast(0))
        }
        return scroll
    }

    /** The same written page, stacked down the screen instead of turned sideways. */
    /**
     * SPEC: the continuous sheet is a plain vertical scroll of written pages. Pages are added in
     * a window around where the reader is, so the whole mushaf scrolls without holding six
     * hundred pages at once.
     */
    private fun fillContinuous(around: Int) {
        val column = findViewById<LinearLayout>(R.id.pageColumn)
        column.removeAllViews()
        val from = (around - 1).coerceAtLeast(1)
        val to = (from + CONTINUOUS_WINDOW).coerceAtMost(QuranPages.PAGE_COUNT)
        addContinuousPages(column, from, to)
        val h = continuousPageHeight()
        pageList.scrollTo(0, (around - from) * h)
        // الصفحات اللي اتبنت من جديد مالهاش ظل: بنرسم ظل التلاوة عليها فورًا.
        pageList.post { paintPlayingState() }
    }

    private fun continuousPageHeight(): Int = (resources.displayMetrics.heightPixels * 0.92f).toInt()

    private fun addContinuousPages(column: LinearLayout, from: Int, to: Int) {
        val h = continuousPageHeight()
        for (page in from..to) {
            val frame = FrameLayout(this)
            frame.layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, h
            )
            frame.addView(writtenPage(page))
            frame.tag = "cont_$page"
            column.addView(frame)
        }
    }

    /** Where the reader is in the continuous sheet, and more pages when the end is near. */
    private fun onContinuousScroll(y: Int) {
        val h = continuousPageHeight().coerceAtLeast(1)
        val column = findViewById<LinearLayout>(R.id.pageColumn)
        val first = (column.getChildAt(0)?.tag as? String)?.removePrefix("cont_")?.toIntOrNull() ?: return
        currentPage = (first + y / h).coerceIn(1, QuranPages.PAGE_COUNT)
        if (y > column.height - 3 * h) {
            val last = (column.getChildAt(column.childCount - 1).tag as? String)
                ?.removePrefix("cont_")?.toIntOrNull() ?: return
            val to = (last + CONTINUOUS_WINDOW).coerceAtMost(QuranPages.PAGE_COUNT)
            if (to > last) addContinuousPages(column, last + 1, to)
        }
    }

    /**
     * SPEC: a surah downloads in the background, with a bar the user can see.
     * «ضغطة بتتبلع في صمت» كانت أسوأ من الفشل: دلوقتي فيه نسبة ظاهرة، ورسالة فشل
     * بالسبب، والصف بيتحول لـ«منزّلة» لما يخلص.
     */
    private val downloadsInFlight = java.util.Collections.synchronizedSet(HashSet<String>())

    internal fun downloadSurah(code: String, surah: Int, onDone: (Boolean) -> Unit = {}) {
        val key = code + "/" + surah
        if (!downloadsInFlight.add(key)) {
            Toast.makeText(this, R.string.listen_downloading, Toast.LENGTH_SHORT).show()
            return
        }
        val bar = android.widget.ProgressBar(this, null, android.R.attr.progressBarStyleHorizontal).apply {
            max = 100
            progress = 0
        }
        val label = android.widget.TextView(this).apply {
            text = getString(R.string.listen_downloading)
            setPadding(dp(16f), dp(8f), dp(16f), dp(4f))
        }
        val box = android.widget.LinearLayout(this).apply {
            orientation = android.widget.LinearLayout.VERTICAL
            addView(label)
            addView(bar, android.widget.LinearLayout.LayoutParams(
                android.view.ViewGroup.LayoutParams.MATCH_PARENT, dp(8f)
            ).apply { setMargins(dp(16f), 0, dp(16f), dp(8f)) })
        }
        val dialog = androidx.appcompat.app.AlertDialog.Builder(this)
            .setTitle(R.string.listen_download)
            .setView(box)
            .setCancelable(false)
            .create()
        runCatching { dialog.show() }
        Thread {
            val result = com.gprayer.app.core.QuranAudio.downloadResult(this, code, surah) { written, total ->
                if (total > 0) {
                    val percent = (written * 100 / total).toInt().coerceIn(0, 100)
                    runOnUiThread {
                        bar.progress = percent
                        label.text = getString(R.string.listen_downloading) + " " +
                            com.gprayer.app.core.Digits.of(percent) + getString(R.string.percent_sign)
                    }
                }
            }
            runOnUiThread {
                downloadsInFlight.remove(key)
                runCatching { dialog.dismiss() }
                val ok = result.ok
                if (ok) {
                    Toast.makeText(this, R.string.listen_download_done, Toast.LENGTH_SHORT).show()
                } else {
                    val why = (result.failure?.name?.lowercase().orEmpty() + " " + result.detail).trim()
                    Toast.makeText(
                        this,
                        getString(R.string.listen_download_failed) + (if (why.isNotEmpty()) " (" + why + ")" else ""),
                        Toast.LENGTH_LONG
                    ).show()
                }
                onDone(ok)
            }
        }.start()
    }

    /** «تجويد» من البالونة أو من قائمة التحديد: تلوين التجويد يتشغّل/يتقفل ويترسم على طول. */
    internal fun toggleTajweed() {
        Prefs.tajweed = !Prefs.tajweed
        android.widget.Toast.makeText(
            this,
            if (Prefs.tajweed) R.string.tajweed_on_toast else R.string.tajweed_off_toast,
            android.widget.Toast.LENGTH_SHORT
        ).show()
        reloadPage()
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

    /**
     * قرار محمد (٢٩ ديسمبر): اللغة ممكن تتغير والتطبيق شغال (من الإعدادات) — الربط بيتأكد
     * عند كل رجوع للقارئ، ولو الحزمة الفعلية اختلفت الصفحة بتتعاد رسمها على طول.
     * (الرسم بيقرا Prefs.translationOn وcurrent().code، ومفتاح كاش الصفحة فيه الاتنين —
     * فإعادة الرسم بتقرا النص المترجم مش نسخة عربية مخزّنة.)
     */
    private fun translationSignature(): String =
        com.gprayer.app.core.LocaleHelper.tag() + "|" +
            com.gprayer.app.core.Prefs.translationOn + "|" +
            (com.gprayer.app.core.TranslationRepository.current(this)?.code ?: "-")

    override fun onResume() {
        super.onResume()
        val before = translationSignature()
        runCatching { com.gprayer.app.core.TranslationRepository.ensureLanguageTranslation(this) }
        val after = translationSignature()
        if (before != after) {
            runCatching {
                android.util.Log.i(
                    "GpTranslation",
                    "language changed while running: $before -> $after (" +
                        com.gprayer.app.core.TranslationRepository.debugLine(this) + ")"
                )
            }
            reloadPage()
        }
    }

    override fun onDestroy() {
        handler.removeCallbacks(hideChrome)
        // SPEC: a screen that is gone must not keep listening or playing. The highlight is a
        // listener on the one controller, so leaving it attached kept the whole page alive.
        listening?.detach()
        listening = null
        // بند ٥٨: الـlistener بيتشال من المشغّل المشترك، وإلا الشاشة تفضل محجوزة في الذاكرة
        // وبتشتغل على واجهة مقفولة.
        controllerListener?.let { runCatching { recitation?.removeListener(it) } }
        controllerListener = null
        fullTick?.let { handler.removeCallbacks(it) }
        fullTick = null
        // قرار محمد (٢٩ ديسمبر): الخروج من الشاشة مش إيقاف للتلاوة. الصوت بيكمّل في
        // الخلفية (RecitationService) لحد ما المستخدم يوقفه بنفسه من المشغّل أو الإشعار.
        // الـlistener بس هو اللي بيتفصل عشان الصفحة ما تفضلش محجوزة في الذاكرة.
        super.onDestroy()
    }
}
