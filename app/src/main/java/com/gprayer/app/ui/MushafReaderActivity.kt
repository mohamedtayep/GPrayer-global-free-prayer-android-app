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
        /** A design direction for the reader: A paper, B glass, C deep night. */
        const val EXTRA_VARIANT = "variant"
    }

    private var variant = "A"

    private lateinit var palette: Palette
    private lateinit var image: MushafPageImageView
    private lateinit var drawer: View

    private var page = 1
    private var surah = 1
    private var ayah = 1
    private var mineLanguage = false

    /** The reader is the page and nothing else: no app bar and no bottom bar. */
    override val showsBottomNav: Boolean get() = false
    override val showsBackArrow: Boolean get() = false

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        palette = Palette.of(this)
        applyPaletteToStatusBar()
        setContentView(R.layout.activity_mushaf_reader)

        variant = intent.getStringExtra(EXTRA_VARIANT) ?: "A"
        if (variant == "C") Prefs.theme = com.gprayer.app.core.AppTheme.DARK

        image = findViewById(R.id.pageImage)
        drawer = findViewById(R.id.drawer)
        image.palette = palette
        image.night = Prefs.theme != com.gprayer.app.core.AppTheme.WHITE

        findViewById<View>(R.id.btnDrawer).setOnClickListener { openDrawer() }
        image.onPageTapped = {
            // a tap on the sheet brings the drawer in and out
            if (drawer.visibility == View.VISIBLE) closeDrawer() else openDrawer()
            true
        }

        mineLanguage = Prefs.mushafMineLanguage && foreignReader()
        val start = intent.getIntExtra(EXTRA_PAGE, Prefs.continuePage.takeIf { it > 0 } ?: 1)
        show(start)
        dressVariant()
        buildDrawer()
    }

    private fun show(number: Int) {
        page = number.coerceIn(1, MushafImages.PAGE_COUNT)
        image.page = page
        if (!image.hasPage()) loadFromBundle()
        surah = runCatching { QuranPages.surahOfPage(this, page) }.getOrDefault(1)
        ayah = 1
        Prefs.continuePage = page
    }

    /** A page that is not on the device yet: shown from the copy that ships with the app. */
    private fun loadFromBundle() {
        var b: Bitmap? = null
        for (ext in listOf("webp", "png")) {
            b = try {
                assets.open("mushaf/p" + page + "." + ext).use { BitmapFactory.decodeStream(it) }
            } catch (e: Exception) {
                null
            }
            if (b != null) break
        }
        if (b != null) image.setBitmap(b)
    }

    /**
     * Three directions, same page and same functions:
     * A - paper: cream ground, framed page, a small drawer button at the foot.
     * B - glass: a thin translucent bar that comes and goes, a round floating drawer button.
     * C - deep night: black ground, a thin gold frame, a soft edge gradient, the button at the foot.
     */
    private fun dressVariant() {
        val root = findViewById<android.widget.FrameLayout>(R.id.mushafRoot)
        val button = findViewById<View>(R.id.btnDrawer)
        val lp = (button.layoutParams as android.widget.FrameLayout.LayoutParams)
        lp.gravity = if (variant == "B") {
            Gravity.BOTTOM or Gravity.CENTER_HORIZONTAL
        } else {
            Gravity.BOTTOM or Gravity.END
        }
        lp.bottomMargin = dp(18f)
        button.layoutParams = lp

        (button as android.widget.ImageButton).setColorFilter(
            if (variant == "B") 0xFF202020.toInt() else palette.text
        )

        if (variant == "B") {
            button.background = android.graphics.drawable.GradientDrawable().apply {
                shape = android.graphics.drawable.GradientDrawable.OVAL
                setColor(0xF2FFFFFF.toInt())
                setStroke(dp(1f), 0x33000000)
            }
            val bar = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                setBackgroundColor(0xCCFFFFFF.toInt())
                setPadding(dp(14f), 0, dp(6f), 0)
            }
            val title = TextView(this).apply {
                text = getString(R.string.mushaf_surah_ayah, QuranMeta.name(surah), Digits.of(ayah))
                textSize = 13.5f
                setTextColor(palette.text)
                gravity = Gravity.CENTER
                Fonts.body(this, this@MushafReaderActivity)
            }
            bar.addView(title, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
            val moon = android.widget.ImageView(this).apply {
                setImageResource(R.drawable.ic_moon)
                setColorFilter(palette.muted)
            }
            val mlp = LinearLayout.LayoutParams(dp(20f), dp(20f))
            mlp.marginEnd = dp(12f)
            bar.addView(moon, mlp)
            root.addView(bar, android.widget.FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, dp(48f), Gravity.TOP
            ))
        }

        if (variant == "C") {
            image.night = true
            val veil = View(this).apply {
                background = android.graphics.drawable.GradientDrawable(
                    android.graphics.drawable.GradientDrawable.Orientation.TOP_BOTTOM,
                    intArrayOf(0x66000000, 0x00000000, 0x00000000, 0x88000000.toInt())
                )
            }
            root.addView(veil, 0, android.widget.FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT
            ))
        }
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

        val where = getString(
            R.string.mushaf_surah_ayah,
            QuranMeta.name(surah),
            Digits.of(ayah)
        )
        column.addView(drawerRow(where, Digits.of(page.toString()), R.drawable.ic_m_menu_book))

        // للأجانب فقط: التبديل بين المصحف وبين النص بلغتهم، في الاتجاهين
        if (foreignReader()) {
            column.addView(drawerSection(R.string.mushaf_section_mode))
            column.addView(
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
        }

        column.addView(drawerSection(R.string.mushaf_section_browse))
        column.addView(drawerRow(getString(R.string.mushaf_surah), QuranMeta.name(surah), R.drawable.ic_list) {
            startActivity(Intent(this, QuranActivity::class.java))
        })
        column.addView(drawerRow(getString(R.string.mushaf_juz), Digits.of(QuranPages.juzOfPage(this, page).toString()), R.drawable.ic_list) {
            startActivity(Intent(this, QuranActivity::class.java))
        })
        column.addView(drawerRow(getString(R.string.mushaf_search), "", R.drawable.ic_list) {
            startActivity(Intent(this, QuranSearchActivity::class.java))
        })
        column.addView(drawerRow(getString(R.string.mushaf_marks), "", R.drawable.ic_m_bookmark) {
            startActivity(Intent(this, QuranActivity::class.java))
        })

        column.addView(drawerSection(R.string.mushaf_section_tafsir))
        column.addView(drawerRow(getString(R.string.mushaf_tafsir), "", R.drawable.ic_m_menu_book) { openTafsir() })
        column.addView(drawerRow(getString(R.string.mushaf_translations), "", R.drawable.ic_m_copy))

        column.addView(drawerSection(R.string.mushaf_section_recite))
        column.addView(drawerRow(getString(R.string.listen_reciter), reciterName(), R.drawable.ic_reader_listen))
        column.addView(drawerRow(getString(R.string.mushaf_repeat), "", R.drawable.ic_reader_listen))
        column.addView(drawerRow(getString(R.string.mushaf_khatma), "", R.drawable.ic_m_bookmark) {
            startActivity(Intent(this, KhatmaActivity::class.java))
        })
        column.addView(drawerRow(getString(R.string.mushaf_hifz), "", R.drawable.ic_m_menu_book) {
            startActivity(Intent(this, HifzTestActivity::class.java))
        })

        column.addView(drawerSection(R.string.mushaf_section_options))
        val dark = Prefs.theme != com.gprayer.app.core.AppTheme.WHITE
        column.addView(
            drawerRow(
                getString(R.string.mushaf_section_options_night),
                getString(if (dark) R.string.mushaf_state_on else R.string.mushaf_state_off),
                if (dark) R.drawable.ic_moon else R.drawable.ic_sun
            ) {
                Prefs.theme = if (dark) com.gprayer.app.core.AppTheme.WHITE else com.gprayer.app.core.AppTheme.DARK
                recreate()
            }
        )
        column.addView(drawerRow(getString(R.string.mushaf_settings), "", R.drawable.ic_list) {
            startActivity(Intent(this, SettingsActivity::class.java))
        })

        column.addView(drawerSection(R.string.mushaf_section_downloads))
        column.addView(drawerRow(getString(R.string.mushaf_pages), "", R.drawable.ic_list) {
            startActivity(Intent(this, DownloadsActivity::class.java))
        })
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
