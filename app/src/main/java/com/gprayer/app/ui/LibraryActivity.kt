package com.gprayer.app.ui

import android.content.Intent
import android.os.Bundle
import android.view.Gravity
import android.view.ViewGroup
import android.widget.LinearLayout
import android.widget.TextView
import com.gprayer.app.R
import com.gprayer.app.core.AdhkarRepository
import com.gprayer.app.core.AppIndex
import com.gprayer.app.core.Fonts
import com.gprayer.app.core.HadithCollection
import com.gprayer.app.core.HadithRepository
import com.gprayer.app.core.Palette
import com.gprayer.app.core.RecentLog
import com.gprayer.app.core.SunnahContent

/**
 * The library — design v19 screen 04.
 *
 * Five flat lines, one per kind of content, each opening its own page: the book, the
 * hadith collections, the remembrances, the names and the on-device times. No cards,
 * no grids; every line is a 56dp row with a 1dp rule under it, exactly as the design.
 */
class LibraryActivity : BaseActivity() {

    private enum class Mode { HOME, BOOKS, CHAPTERS, ADHKAR, SUNNAH, TOOLS }

    private lateinit var palette: Palette
    private lateinit var container: LinearLayout
    private lateinit var screenTitle: TextView
    private lateinit var screenSub: TextView
    private var mode = Mode.HOME
    private var openCollection: String? = null

    private val sunanKeys = listOf("abudawud", "tirmidhi", "nasai", "ibnmajah")

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_library)
        palette = Palette.of(this)
        applyPaletteToStatusBar()
        container = findViewById(R.id.libraryContainer)
        findViewById<android.widget.ImageButton>(R.id.libHome).apply {
            setColorFilter(palette.gold)
            setOnClickListener {
                startActivity(
                    android.content.Intent(this@LibraryActivity, MainActivity::class.java)
                        .addFlags(android.content.Intent.FLAG_ACTIVITY_CLEAR_TOP or android.content.Intent.FLAG_ACTIVITY_SINGLE_TOP)
                )
            }
        }
        screenTitle = findViewById(R.id.screenTitle)
        screenSub = findViewById(R.id.screenSub)
        Fonts.headline(screenTitle, this)
        Fonts.body(screenSub, this)
        findViewById<com.gprayer.app.ui.views.BottomTabsView>(R.id.bottomTabs)?.show(BottomNav.LIBRARY)
        build()
    }

    private fun dp(value: Float): Int = (value * resources.displayMetrics.density).toInt()

    // ------------------------------------------------------------------ rows

    /** A heading above a group of cards. */
    private fun sectionTitle(titleRes: Int) {
        val title = TextView(this).apply {
            text = getString(titleRes)
            textSize = 12.5f
            setTextColor(palette.gold)
            setPadding(dp(18f), dp(8f), dp(18f), dp(4f))
            Fonts.body(this, this@LibraryActivity, isBold = true)
        }
        container.addView(title)
    }

    /** Square cards, three to a row: the icon above, the name under it. */
    private fun cardRow(vararg cards: Triple<Int, Int, () -> Unit>) {
        val row = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            // Smaller cards leave the row short of the edge; centring them keeps the group
            // balanced instead of hanging off the right side.
            gravity = Gravity.CENTER
            setPadding(dp(12f), 0, dp(12f), dp(2f))
        }
        val gap = dp(6f).toInt()
        val screen = resources.displayMetrics.widthPixels
        // Three equal squares in a row: the side is measured from the screen minus the row's own
        // padding and the two gaps, so the columns come out identical and nothing is cut at the edge.
        // SPEC: the user's decision (19 Dec) - the whole library on one screen, so the cards are
        // smaller than the screen would allow: the width gives the ceiling, this cap the size.
        val side = dp(74f).toInt()
        for ((index, card) in cards.withIndex()) {
            val view = LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL
                gravity = Gravity.CENTER
                isClickable = true
                isFocusable = true
                background = android.graphics.drawable.GradientDrawable().apply {
                    cornerRadius = dp(14f).toFloat()
                    setColor(palette.card)
                    setStroke(dp(1f), palette.stroke)
                }
                setOnClickListener { card.third() }
            }
            val icon = android.widget.ImageView(this).apply {
                setImageResource(card.first)
                setColorFilter(palette.gold)
            }
            view.addView(icon, LinearLayout.LayoutParams(dp(22f).toInt(), dp(22f).toInt()))
            val label = TextView(this).apply {
                text = getString(card.second)
                textSize = 12f
                gravity = Gravity.CENTER
                setTextColor(palette.text)
                // A long name wraps to two lines inside the card instead of being cut at its edge.
                maxLines = 2
                ellipsize = android.text.TextUtils.TruncateAt.END
                includeFontPadding = false
                setPadding(dp(3f).toInt(), dp(3f).toInt(), dp(3f).toInt(), dp(3f).toInt())
                Fonts.body(this, this@LibraryActivity, isBold = true)
            }
            // The name must wrap inside the card: without a width it was wider than the card
            // and «الرقية الشرعية» ran out over both edges.
            view.addView(label, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))
            // SPEC: the user's decision (19 Dec) - the group fills the width: equal weights, so two
            // cards share the row and three share it between them, with no empty slot left over.
            row.addView(view, LinearLayout.LayoutParams(0, side, 1f).apply {
                if (index < cards.size - 1) marginEnd = gap
            })
        }
        container.addView(row)
    }

    private fun row(title: String, sub: String, accent: Boolean = false, open: () -> Unit) {
        // SPEC screen 04: the name sits on the right, the detail on the left of the same line.
        val wrap = LinearLayout(this)
        wrap.orientation = LinearLayout.HORIZONTAL
        wrap.gravity = Gravity.CENTER_VERTICAL
        wrap.minimumHeight = dp(56f)
        wrap.setPadding(dp(20f), dp(16f), dp(20f), dp(16f))
        wrap.isClickable = true
        wrap.isFocusable = true
        wrap.background = androidx.core.content.ContextCompat.getDrawable(this, R.drawable.row_bottom_border)
        wrap.setOnClickListener { open() }

        val name = TextView(this)
        name.text = title
        name.textSize = 16f
        name.setTextColor(if (accent) palette.gold else palette.text)
        Fonts.body(name, this)
        wrap.addView(name, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))

        if (sub.isNotBlank()) {
            val detail = TextView(this)
            detail.text = sub
            detail.textSize = 12f
            detail.gravity = Gravity.END
            detail.setTextColor(palette.muted)
            Fonts.body(detail, this)
            val lp = LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT)
            lp.marginStart = dp(10f)
            wrap.addView(detail, lp)
        }

        container.addView(wrap, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))
    }

    private fun back() {
        row(getString(R.string.lib_back_library), "", accent = true) { goHome() }
    }

    private fun header(title: String, sub: String) {
        screenTitle.text = title
        screenSub.text = sub
    }

    // ------------------------------------------------------------------ pages

    private fun build() {
        container.removeAllViews()
        when (mode) {
            Mode.HOME -> {
                header(getString(R.string.library_title), getString(R.string.lib_sub_offline))
                // SPEC: the library is a grid of small square cards, grouped under clear
                // headings, so a whole section is seen at once instead of scrolled through.
                sectionTitle(R.string.lib_group_quran)
                cardRow(
                    Triple(R.drawable.ic_set_mushaf, R.string.lib_card_quran) {
                        // SPEC: the library opens the reader itself at the last position. The
                        // index lives inside the reader, so there is no index screen here.
                        startActivity(
                            Intent(this, QuranReaderActivity::class.java)
                                .putExtra(QuranReaderActivity.EXTRA_PAGE, com.gprayer.app.core.Prefs.quranLastPage)
                        )
                    },
                    Triple(R.drawable.ic_set_radio, R.string.tools_radio) {
                        startActivity(Intent(this, RadioActivity::class.java))
                    }
                )
                sectionTitle(R.string.lib_group_hadith)
                cardRow(
                    Triple(R.drawable.ic_set_book, R.string.lib_row_hadith) {
                        mode = Mode.BOOKS; build()
                    },
                    Triple(R.drawable.ic_set_search, R.string.lib_row_search) {
                        startActivity(Intent(this, HadithSearchActivity::class.java))
                    }
                )
                sectionTitle(R.string.lib_group_adhkar)
                cardRow(
                    Triple(R.drawable.ic_set_tasbih, R.string.lib_row_adhkar) {
                        mode = Mode.ADHKAR; build()
                    },
                    Triple(R.drawable.ic_set_dua, R.string.lib_row_duas) {
                        startActivity(Intent(this, DuasActivity::class.java))
                    },
                    Triple(R.drawable.ic_set_ruqya, R.string.lib_row_ruqya) {
                        startActivity(Intent(this, RuqyaActivity::class.java))
                    }
                )
                // SPEC: the counter had no door anywhere in the app: it opens from its own card.
                cardRow(
                    Triple(R.drawable.ic_set_tasbih, R.string.tasbih_title) {
                        startActivity(Intent(this, com.gprayer.app.ui.TasbihActivity::class.java))
                    }
                )
                sectionTitle(R.string.lib_group_names)
                cardRow(
                    Triple(R.drawable.ic_set_names, R.string.lib_row_names) {
                        startActivity(Intent(this, NamesActivity::class.java))
                    },
                    Triple(R.drawable.ic_set_mosque, R.string.lib_row_sunnah_books) {
                        startActivity(Intent(this, SunnahActivity::class.java))
                    }
                )
                sectionTitle(R.string.lib_group_books)
                cardRow(
                    Triple(R.drawable.ic_set_shelf, R.string.lib_book_tibb) {
                        startActivity(
                            Intent(this, BookActivity::class.java)
                                .putExtra(BookActivity.EXTRA_BOOK, BookActivity.TIBB)
                        )
                    }
                )
                sectionTitle(R.string.lib_group_downloads)
                cardRow(
                    Triple(R.drawable.ic_set_headphones, R.string.downloads_title) {
                        startActivity(Intent(this, DownloadsActivity::class.java))
                    },
                    Triple(R.drawable.ic_set_calendar, R.string.tools_month) {
                        startActivity(Intent(this, MonthActivity::class.java))
                    },
                    Triple(R.drawable.ic_set_crescent, R.string.lib_row_imsakiyya) {
                        startActivity(Intent(this, ImsakiyyaActivity::class.java))
                    }
                )
            }

            Mode.BOOKS -> {
                header(getString(R.string.lib_row_hadith), getString(R.string.lib_row_hadith_sub))
                back()
                row(getString(R.string.lib_row_search), getString(R.string.lib_hint_chapter)) {
                    startActivity(Intent(this, HadithSearchActivity::class.java))
                }
                for (key in listOf("bukhari", "muslim") + sunanKeys) {
                    val collection = HadithRepository.collection(this, key) ?: continue
                    row(
                        collection.name,
                        resources.getQuantityString(R.plurals.hadith_count, collection.count, collection.count)
                    ) {
                        openCollection = key
                        mode = Mode.CHAPTERS
                        build()
                    }
                }
                row(getString(R.string.lib_section_sunnah), getString(R.string.lib_hint_sunnah)) {
                    mode = Mode.SUNNAH; build()
                }
            }

            Mode.CHAPTERS -> {
                val key = openCollection
                val collection = key?.let { HadithRepository.collection(this, it) }
                if (collection == null) { mode = Mode.BOOKS; build(); return }
                header(collection.name, resources.getQuantityString(R.plurals.hadith_count, collection.count, collection.count))
                back()
                val marks = com.gprayer.app.core.HadithMarks.all(this).size
                if (marks > 0) row(getString(R.string.marks_title), com.gprayer.app.core.Digits.of(marks)) { showMarks() }
                for (chapter in collection.chapters) {
                    val count = chapter.last - chapter.first + 1
                    row(chapter.title, resources.getQuantityString(R.plurals.hadith_count, count, count)) {
                        openChapter(collection, chapter.id, chapter.title)
                    }
                }
            }

            Mode.ADHKAR -> {
                header(getString(R.string.lib_row_adhkar), getString(R.string.lib_row_adhkar_sub))
                back()
                val morning = AdhkarRepository.chapter(this, AdhkarRepository.MORNING_EVENING)
                if (morning != null) {
                    row(morning.title, resources.getQuantityString(R.plurals.adhkar_count, morning.items.size, morning.items.size)) {
                        openAdhkar(morning.id, morning.title)
                    }
                }
                for (chapter in AdhkarRepository.chapters(this)) {
                    if (morning != null && chapter.id == morning.id) continue
                    row(chapter.title, resources.getQuantityString(R.plurals.adhkar_count, chapter.items.size, chapter.items.size)) {
                        openAdhkar(chapter.id, chapter.title)
                    }
                }
            }

            Mode.SUNNAH -> {
                header(getString(R.string.lib_section_sunnah), getString(R.string.lib_hint_sunnah))
                back()
                for (item in SunnahContent.nawafil + SunnahContent.occasions) {
                    row(item.title, item.time) {
                        showSunnah(item.title, item.rakats, item.time, item.note, item.source)
                    }
                }
            }

            Mode.TOOLS -> {
                header(getString(R.string.lib_row_times), getString(R.string.lib_row_times_sub))
                back()
                row(getString(R.string.tools_month), getString(R.string.lib_tool_month_sub)) {
                    startActivity(Intent(this, MonthActivity::class.java))
                }
                row(getString(R.string.tools_qibla), getString(R.string.lib_tool_qibla_sub)) {
                    startActivity(Intent(this, QiblaActivity::class.java))
                }
                row(getString(R.string.tools_hijri), getString(R.string.lib_tool_hijri_sub)) {
                    startActivity(Intent(this, HijriActivity::class.java))
                }
                row(getString(R.string.tools_zakat), getString(R.string.lib_tool_zakat_sub)) {
                    startActivity(Intent(this, ZakatActivity::class.java))
                }
                row(getString(R.string.khatma_title), getString(R.string.lib_tool_khatma_sub)) {
                    startActivity(Intent(this, KhatmaActivity::class.java))
                }
                row(getString(R.string.log_title), getString(R.string.lib_tool_log_sub)) {
                    startActivity(Intent(this, ReadingLogActivity::class.java))
                }
                row(getString(R.string.tools_radio), getString(R.string.lib_tool_radio_sub)) {
                    startActivity(Intent(this, RadioActivity::class.java))
                }
            }
        }
    }

    private fun goHome() {
        mode = Mode.HOME
        openCollection = null
        build()
    }

    private fun openChapter(collection: HadithCollection, chapterId: Int, title: String) {
        RecentLog.push(this, RecentLog.Entry(AppIndex.KIND_HADITH, collection.key, chapterId, title, collection.name))
        startActivity(
            Intent(this, HadithChapterActivity::class.java)
                .putExtra(HadithChapterActivity.EXTRA_KEY, collection.key)
                .putExtra(HadithChapterActivity.EXTRA_CHAPTER, chapterId)
                .putExtra(HadithChapterActivity.EXTRA_TITLE, title)
        )
    }

    private fun showMarks() {
        val marks = com.gprayer.app.core.HadithMarks.all(this)
        if (marks.isEmpty()) {
            android.widget.Toast.makeText(this, R.string.marks_empty, android.widget.Toast.LENGTH_SHORT).show()
            return
        }
        val labels = marks.map { "${it.collection} · ${it.number}" }.toTypedArray()
        androidx.appcompat.app.AlertDialog.Builder(this)
            .setTitle(R.string.marks_title)
            .setItems(labels) { _, which ->
                val mark = marks[which]
                val collection = HadithRepository.collection(this, mark.collection)
                val rows = HadithRepository.hadiths(this, mark.collection, mark.chapter)
                val text = rows.firstOrNull { it.first == mark.number }?.second ?: mark.preview
                HadithSheet.show(this, palette, mark.collection, collection?.name.orEmpty(), mark.chapter, mark.number, text)
            }
            .show()
    }

    private fun openAdhkar(id: Int, title: String) {
        RecentLog.push(this, RecentLog.Entry(AppIndex.KIND_ADHKAR, "", id, title, getString(R.string.lib_row_adhkar)))
        startActivity(
            Intent(this, AdhkarChapterActivity::class.java)
                .putExtra(AdhkarChapterActivity.EXTRA_ID, id)
                .putExtra(AdhkarChapterActivity.EXTRA_TITLE, title)
        )
    }

    private fun showSunnah(title: String, rakats: String, time: String, note: String, source: String) {
        val body = buildString {
            append(rakats); append("\n\n"); append(time)
            if (note.isNotBlank()) { append("\n\n"); append(note) }
            append("\n\n"); append(getString(R.string.hadith_source, source))
        }
        androidx.appcompat.app.AlertDialog.Builder(this)
            .setTitle(title)
            .setMessage(body)
            .setPositiveButton(R.string.close, null)
            .show()
    }
}
