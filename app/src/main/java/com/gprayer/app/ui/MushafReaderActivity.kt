package com.gprayer.app.ui

import android.content.Intent
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.os.Bundle
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast
import com.gprayer.app.R
import com.gprayer.app.core.Digits
import com.gprayer.app.core.Fonts
import com.gprayer.app.core.MushafImages
import com.gprayer.app.core.Palette
import com.gprayer.app.core.Prefs
import com.gprayer.app.core.QuranAudio
import com.gprayer.app.core.QuranMeta
import com.gprayer.app.core.QuranPages
import com.gprayer.app.ui.views.MushafPageImageView

/**
 * The reader: the printed page with its frame, and one way in - the drawer.
 *
 * SPEC (محمد): «مفيش برا غير زرار الدرج» — the page fills the screen, and everything else
 * (the two reading modes, browsing, search, marks, tafsir, recitation, khatma, memorisation,
 * the appendices, the settings and the night switch) lives in the drawer. The screens behind
 * those entries are the ones 1.0.50 already had; the reader only opens them.
 */
class MushafReaderActivity : BaseActivity() {

    companion object {
        const val EXTRA_PAGE = "page"
    }

    private lateinit var palette: Palette
    private lateinit var image: MushafPageImageView
    private lateinit var drawer: View

    private var page = 1
    private var surah = 1
    private var ayah = 1
    private lateinit var topBar: View
    private lateinit var title: TextView
    private val hideBar = Runnable { topBar.animate().alpha(0f).setDuration(180).start() }

    private var mineLanguage = false
    /** The one open drawer section; -1 means all closed. The first opens by itself. */
    private var openSection = 0
    private var player: android.media.MediaPlayer? = null

    /** The reader is the page and nothing else: no app bar and no bottom bar. */
    override val showsBottomNav: Boolean get() = false
    override val showsBackArrow: Boolean get() = false

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        palette = Palette.of(this)
        applyPaletteToStatusBar()
        setContentView(R.layout.activity_mushaf_reader)

        image = findViewById(R.id.pageImage)
        drawer = findViewById(R.id.drawer)
        image.palette = palette
        image.framed = false
        image.night = Prefs.theme != com.gprayer.app.core.AppTheme.WHITE
        dressPaper()

        findViewById<View>(R.id.btnDrawer).setOnClickListener { openDrawer() }
        findViewById<View>(R.id.btnCloseDrawer).setOnClickListener { closeDrawer() }
        findViewById<View>(R.id.playerPlay).setOnClickListener { startRecitation() }
        findViewById<View>(R.id.playerStop).setOnClickListener { stopRecitation() }
        (findViewById<android.widget.ImageButton>(R.id.btnDrawer)).setColorFilter(palette.text)

        // the thin bar over the page: it comes with a tap and leaves on its own, and the band
        // it sits in stays reserved, so the page never slides under it
        topBar = findViewById(R.id.topBar)
        title = findViewById(R.id.topTitle)
        findViewById<View>(R.id.btnTheme).setOnClickListener { toggleTheme() }
        image.onPageTapped = {
            if (drawer.visibility == View.VISIBLE) {
                closeDrawer()
            } else {
                // a tap on the sheet opens the verse sheet for the first verse of the page
                AyahSheet(this, palette, surah, ayah.coerceAtLeast(1)).show()
            }
            true
        }

        // landscape: the sheet fills the height, so the reserved bands shrink to nothing
        val root = findViewById<View>(R.id.mushafRoot)
        root.addOnLayoutChangeListener { _, l, t, r, b, _, _, _, _ ->
            val wide = (r - l) > (b - t)
            val page = findViewById<View>(R.id.pageImage)
            val lp = page.layoutParams as LinearLayout.LayoutParams
            lp.bottomMargin = if (wide) 0 else dp(58f)
            page.layoutParams = lp
            findViewById<View>(R.id.topBarHost).layoutParams =
                (findViewById<View>(R.id.topBarHost).layoutParams as LinearLayout.LayoutParams)
                    .apply { height = if (wide) 0 else dp(48f) }
        }

        mineLanguage = Prefs.mushafMineLanguage && foreignReader()
        val start = intent.getIntExtra(EXTRA_PAGE, Prefs.continuePage.takeIf { it > 0 } ?: 1)
        show(start)
        showBar()
        scheduleAutoTurn()
        buildDrawer()
    }

    private fun show(number: Int) {
        page = number.coerceIn(1, MushafImages.PAGE_COUNT)
        image.page = page
        if (!image.hasPage()) loadFromBundle()
        surah = runCatching { QuranPages.surahOfPage(this, page) }.getOrDefault(1)
        ayah = 1
        Prefs.continuePage = page
        if (::title.isInitialized) paintBar()
    }

    /** A page that is not on the device yet: shown from the copy that ships with the app. */
    private fun loadFromBundle() {
        image.bundlePage()?.let { image.setBitmap(it) }
    }

    /** Three day papers: warm cream, clean white, and a deeper cream with a quieter frame. */
    private fun dressPaper() {
        val night = Prefs.theme != com.gprayer.app.core.AppTheme.WHITE
        val root = findViewById<View>(R.id.mushafRoot)
        if (night) {
            when (Prefs.mushafNightPaper) {
                1 -> {
                    root.setBackgroundColor(0xFF0B1220.toInt())
                    image.frameColor = 0xFF8FA6C8.toInt()
                }
                2 -> {
                    root.setBackgroundColor(0xFF2A211B.toInt())
                    image.frameColor = 0xFFC9A227.toInt()
                }
                else -> {
                    root.setBackgroundColor(0xFF2A2C2E.toInt())
                    image.frameColor = 0xFFD8B04A.toInt()
                }
            }
            return
        }
        when (Prefs.mushafPaper) {
            1 -> {
                root.setBackgroundColor(0xFFFBFBF9.toInt())
                image.frameColor = 0xFFC9B18A.toInt()
            }
            2 -> {
                root.setBackgroundColor(0xFFEADFC4.toInt())
                image.frameColor = 0xFFA98B5B.toInt()
            }
            else -> {
                root.setBackgroundColor(0xFFF4E8CF.toInt())
                image.frameColor = 0xFFB08D57.toInt()
            }
        }
    }

    /** التمرير التلقائي: a page turns on its own at the speed the reader picked. */
    private fun autoTurnName(): String = when (Prefs.mushafAutoTurn) {
        1 -> getString(R.string.mushaf_auto_slow)
        2 -> getString(R.string.mushaf_auto_medium)
        3 -> getString(R.string.mushaf_auto_fast)
        else -> getString(R.string.mushaf_state_off)
    }

    private fun scheduleAutoTurn() {
        turnHandler.removeCallbacks(turnTask)
        val seconds = when (Prefs.mushafAutoTurn) {
            1 -> 90L
            2 -> 60L
            3 -> 35L
            else -> 0L
        }
        if (seconds > 0) turnHandler.postDelayed(turnTask, seconds * 1000)
    }

    private val turnHandler = android.os.Handler(android.os.Looper.getMainLooper())
    private val turnTask = object : Runnable {
        override fun run() {
            if (Prefs.mushafAutoTurn == 0) return
            if (page < MushafImages.PAGE_COUNT) {
                show(page + 1)
                showBar()
            }
            scheduleAutoTurn()
        }
    }

    override fun onDestroy() {
        player?.release()
        player = null
        super.onDestroy()
    }

    private fun showBar() {
        topBar.animate().cancel()
        topBar.animate().alpha(1f).setDuration(140).start()
        topBar.removeCallbacks(hideBar)
        topBar.postDelayed(hideBar, 4000)
    }

    private fun toggleTheme() {
        Prefs.theme = if (Prefs.theme == com.gprayer.app.core.AppTheme.WHITE) {
            com.gprayer.app.core.AppTheme.DARK
        } else {
            com.gprayer.app.core.AppTheme.WHITE
        }
        recreate()
    }

    private fun paintBar() {
        title.text = getString(
            R.string.mushaf_bar_place,
            QuranMeta.name(surah),
            Digits.of(QuranPages.juzOfPage(this, page).toString())
        )
        Fonts.body(title, this)
        val dark = Prefs.theme != com.gprayer.app.core.AppTheme.WHITE
        // the glass takes the theme: cream by day, near-black by night
        topBar.setBackgroundColor(if (dark) 0xE61A1C20.toInt() else 0xE6FDF8EE.toInt())
        findViewById<android.widget.ImageButton>(R.id.btnTheme).apply {
            setImageResource(if (dark) R.drawable.ic_sun else R.drawable.ic_moon)
            setColorFilter(palette.muted)
        }
    }

    /** A compact player above the drawer band: it appears while the recitation runs. */
    private fun startRecitation() {
        val code = Prefs.quranReciter
        val url = QuranAudio.url(this, code, surah) ?: return
        player?.release()
        player = android.media.MediaPlayer().apply {
            setDataSource(url)
            setOnPreparedListener { mp ->
                mp.start()
                findViewById<View>(R.id.playerBar).visibility = View.VISIBLE
                findViewById<TextView>(R.id.playerLabel).text = getString(
                    R.string.mushaf_player_label,
                    QuranAudio.reciter(this@MushafReaderActivity, code)?.arabic ?: QuranAudio.DEFAULT,
                    QuranMeta.name(surah)
                )
                tick()
            }
            setOnCompletionListener { stopRecitation() }
            prepareAsync()
        }
    }

    private fun tick() {
        val mp = player ?: return
        runCatching {
            if (mp.isPlaying && mp.duration > 0) {
                findViewById<android.widget.ProgressBar>(R.id.playerProgress).progress =
                    (mp.currentPosition * 1000 / mp.duration)
            }
        }
        findViewById<View>(R.id.playerBar).postDelayed({ if (player != null) tick() }, 500)
    }

    private fun stopRecitation() {
        player?.release()
        player = null
        findViewById<View>(R.id.playerBar).visibility = View.GONE
    }

    private fun openDrawer() {
        drawer.visibility = View.VISIBLE
        buildDrawer()
    }

    private fun closeDrawer() {
        drawer.visibility = View.GONE
    }

    /** Arabic reads the printed page; any other language gets the switch to its own translation. */
    private fun foreignReader(): Boolean {
        val tag = resources.configuration.locales[0].language
        return tag.isNotEmpty() && tag != "ar"
    }

    private fun buildDrawer() {
        val column = findViewById<LinearLayout>(R.id.drawerColumn)
        column.removeAllViews()

        // كل قسم يتقفل ويتفتح بضغطة، وقسم واحد مفتوح في المرة - زي آيات
        val sections = ArrayList<Pair<Int, List<View>>>()

        if (foreignReader()) {
            sections.add(
                R.string.mushaf_section_mode to listOf(
                    drawerRow(
                        getString(if (mineLanguage) R.string.mushaf_mode_mine else R.string.mushaf_mode_mushaf),
                        getString(if (mineLanguage) R.string.mushaf_mode_on else R.string.mushaf_mode_off),
                        R.drawable.ic_m_menu_book
                    ) {
                        mineLanguage = !mineLanguage
                        Prefs.mushafMineLanguage = mineLanguage
                        buildDrawer()
                    }
                )
            )
        }

        sections.add(
            R.string.mushaf_section_browse to listOf(
                drawerRow(getString(R.string.mushaf_surah), QuranMeta.name(surah), R.drawable.ic_m_menu_book) {
                    startActivity(Intent(this, QuranActivity::class.java))
                },
                drawerRow(getString(R.string.mushaf_juz), Digits.of(QuranPages.juzOfPage(this, page).toString()), R.drawable.ic_m_layers) {
                    startActivity(Intent(this, QuranActivity::class.java))
                },
                drawerRow(getString(R.string.mushaf_search), "", R.drawable.ic_m_search) {
                    startActivity(Intent(this, QuranSearchActivity::class.java))
                }
            )
        )

        sections.add(
            R.string.mushaf_marks to listOf(
                drawerRow(getString(R.string.mushaf_marks), "", R.drawable.ic_m_bookmark) {
                    startActivity(Intent(this, QuranActivity::class.java))
                }
            )
        )

        sections.add(
            R.string.mushaf_section_tafsir to listOf(
                drawerRow(getString(R.string.mushaf_tafsir), "", R.drawable.ic_tool_book_leaf) { openTafsir() },
                drawerRow(getString(R.string.mushaf_translations), "", R.drawable.ic_reader_globe),
                drawerRow(getString(R.string.panel_words), "", R.drawable.ic_m_copy) { openTafsir() },
                drawerRow(getString(R.string.panel_asbab), "", R.drawable.ic_tool_book) { openTafsir() }
            )
        )

        sections.add(
            R.string.mushaf_section_recite to listOf(
                drawerRow(getString(R.string.panel_listen), reciterName(), R.drawable.ic_reader_listen) {
                    startRecitation()
                    closeDrawer()
                },
                drawerRow(getString(R.string.mushaf_repeat), "", R.drawable.ic_m_repeat),
                drawerRow(getString(R.string.mushaf_auto_turn), autoTurnName(), R.drawable.ic_m_repeat) {
                    Prefs.mushafAutoTurn = (Prefs.mushafAutoTurn + 1) % 4
                    scheduleAutoTurn()
                    buildDrawer()
                },
                drawerRow(getString(R.string.mushaf_khatma), "", R.drawable.ic_tool_calendar) {
                    startActivity(Intent(this, KhatmaActivity::class.java))
                },
                drawerRow(getString(R.string.mushaf_hifz), "", R.drawable.ic_m_hifz) {
                    startActivity(Intent(this, HifzTestActivity::class.java))
                }
            )
        )

        val dark = Prefs.theme != com.gprayer.app.core.AppTheme.WHITE
        sections.add(
            R.string.mushaf_section_options to listOf(
                drawerRow(
                    getString(R.string.mushaf_section_options_night),
                    getString(if (dark) R.string.mushaf_state_on else R.string.mushaf_state_off),
                    if (dark) R.drawable.ic_moon else R.drawable.ic_sun
                ) {
                    Prefs.theme = if (dark) com.gprayer.app.core.AppTheme.WHITE else com.gprayer.app.core.AppTheme.DARK
                    recreate()
                },
                drawerRow(getString(R.string.mushaf_settings), "", R.drawable.ic_m_settings) {
                    startActivity(Intent(this, SettingsActivity::class.java))
                }
            )
        )

        sections.add(
            R.string.mushaf_section_downloads to listOf(
                drawerRow(
                    getString(R.string.mushaf_pages),
                    if (com.gprayer.app.core.MushafDownload.isReady(this)) "" else getString(R.string.mushaf_download_needed),
                    R.drawable.ic_m_page
                ) {
                    startActivity(
                        Intent(
                            this,
                            if (com.gprayer.app.core.MushafDownload.isReady(this)) DownloadsActivity::class.java
                            else MushafDownloadActivity::class.java
                        )
                    )
                },
                drawerRow(getString(R.string.mushaf_recitations), "", R.drawable.ic_m_download),
                drawerRow(getString(R.string.mushaf_tafsirs), "", R.drawable.ic_m_download)
            )
        )

        if (openSection !in sections.indices) openSection = 0
        sections.forEachIndexed { index, (titleRes, rows) ->
            val open = index == openSection
            column.addView(drawerHeader(titleRes, open) {
                openSection = if (open) -1 else index
                buildDrawer()
            })
            if (open) rows.forEach { column.addView(it) }
        }
    }

    private fun drawerHeader(titleRes: Int, open: Boolean, onClick: () -> Unit): View {
        val row = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(14f), 0, dp(14f), 0)
            isClickable = true
            setOnClickListener { onClick() }
        }
        val title = TextView(this).apply {
            text = getString(titleRes)
            textSize = 13f
            setTextColor(palette.gold)
            Fonts.body(this, this@MushafReaderActivity, isBold = true)
        }
        row.addView(title, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        val chevron = TextView(this).apply {
            text = if (open) "\u25B4" else "\u25BE"
            textSize = 13f
            setTextColor(palette.gold)
        }
        row.addView(chevron)
        val wrap = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        wrap.addView(row, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(48f)))
        wrap.addView(View(this).apply { setBackgroundColor(palette.divider) },
            LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 1))
        return wrap
    }

    private fun reciterName(): String =
        QuranAudio.reciter(this, Prefs.quranReciter)?.arabic ?: QuranAudio.DEFAULT

    private fun drawerRow(
        label: String,
        value: String,
        iconRes: Int = 0,
        onClick: (() -> Unit)? = null
    ): View {
        val wrap = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        val row = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(14f), 0, dp(14f), 0)
            isClickable = true
            onClick?.let { action -> setOnClickListener { action() } }
        }
        if (iconRes != 0) {
            val icon = android.widget.ImageView(this).apply {
                setImageResource(iconRes)
                setColorFilter(palette.muted)
            }
            val lp = LinearLayout.LayoutParams(dp(18f), dp(18f))
            lp.marginEnd = dp(10f)
            row.addView(icon, lp)
        }
        val name = TextView(this).apply {
            text = label
            textSize = 14f
            setTextColor(palette.text)
            Fonts.body(this, this@MushafReaderActivity)
        }
        row.addView(name, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        if (value.isNotEmpty()) {
            val v = TextView(this).apply {
                text = value
                textSize = 12.5f
                setTextColor(palette.muted)
                Fonts.body(this, this@MushafReaderActivity)
            }
            row.addView(v)
        }
        wrap.addView(row, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(48f)))
        wrap.addView(View(this).apply { setBackgroundColor(palette.divider) },
            LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 1))
        return wrap
    }

    private fun drawerSection(titleRes: Int): View = TextView(this).apply {
        text = getString(titleRes)
        textSize = 12.5f
        setTextColor(palette.gold)
        setPadding(dp(14f), dp(14f), dp(14f), dp(6f))
        Fonts.body(this, this@MushafReaderActivity, isBold = true)
    }

    private fun openTafsir() {
        startActivity(
            Intent(this, QuranReaderActivity::class.java)
                .putExtra(QuranReaderActivity.EXTRA_PAGE, page)
        )
    }

    private fun dp(value: Float): Int = (value * resources.displayMetrics.density).toInt()
}
