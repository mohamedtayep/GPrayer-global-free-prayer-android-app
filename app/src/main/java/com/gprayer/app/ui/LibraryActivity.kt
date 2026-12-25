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
class LibraryActivity : BaseActivity(), BottomNav.Tabbed {

    /** الشاشة بتعلن تابها بنفسها؛ البار بيقرأ منها مش بيحسبه */
    override val tab = BottomNav.LIBRARY


    private enum class Mode { HOME, BOOKS, CHAPTERS, ADHKAR, SUNNAH, OCCASIONS, TOOLS }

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
            // إيقاع رأسي واحد: ١٦ فوق العنوان و٨ تحته، فالمسافات بين الصفوف والأقسام متساوية
            setPadding(dp(18f), dp(16f), dp(18f), dp(8f))
            Fonts.body(this, this@LibraryActivity, isBold = true)
        }
        container.addView(title)
    }

    /** Square cards, three to a row: the icon above, the name under it. */
    private fun cardRow(vararg cards: Triple<Int, Int, () -> Unit>) {
        // أكتر من ٣ كروت في الصف بتتقسم: صف ٤ كروت كان بيعمل كروت أضيق من الباقي
        if (cards.size > 3) {
            for (chunk in cards.toList().chunked(3)) {
                cardRow(*chunk.toTypedArray())
            }
            return
        }
        val row = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            setPadding(dp(12f), 0, dp(12f), dp(16f))
        }
        val gap = dp(8f).toInt()
        // Three equal columns, laid out by weight instead of a measured side: a side computed
        // from displayMetrics came out a few pixels too wide on a real phone, and the leftmost
        // card of every three-card row was cut at the edge. A weighted column can never overflow
        // the row, whatever the screen says its width is.
        val columns = 3
        for ((index, card) in cards.withIndex()) {
            val view = LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL
                gravity = Gravity.CENTER
                isClickable = true
                isFocusable = true
                background = android.graphics.drawable.GradientDrawable().apply {
                    cornerRadius = dp(14f).toFloat()
                    setColor(palette.card)
                    // حدود الهوية: ١dp بلون الحدود الرسمي، مش رمادي تقيل
                    setStroke(Math.max(1, dp(1f)), palette.stroke)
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
                gravity = Gravity.CENTER
                setTextColor(palette.text)
                // اسم طويل بيصغر تلقائيًا لحد ٣ سطور بدل ما يتقطع: «صلوات المناسبات» و«الأسماء الحسنى»
                androidx.core.widget.TextViewCompat.setAutoSizeTextTypeUniformWithConfiguration(
                    this, 9, 11, 1, android.util.TypedValue.COMPLEX_UNIT_SP
                )
                maxLines = 3
                ellipsize = android.text.TextUtils.TruncateAt.END
                includeFontPadding = false
                setPadding(dp(6f).toInt(), dp(6f).toInt(), dp(6f).toInt(), dp(6f).toInt())
                Fonts.body(this, this@LibraryActivity, isBold = true)
            }
            view.addView(label)
            // كارت بارتفاع ثابت: المربّع كان بيكبر مع طول الاسم، فكروت الصف الواحد
            // كانت بتطلع ٢٥٠px في صف و١٨٧px في صف تاني. الارتفاع الثابت بيوحّدهم.
            val cell = android.widget.FrameLayout(this).apply {
                addView(view, LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT
                ))
            }
            row.addView(cell, LinearLayout.LayoutParams(0, dp(96f).toInt()).apply {
                weight = 1f
                // SPEC: every column is the same width in every row - the empty slot of a
                // two-card row keeps its gap, so no card is ever a different size.
                if (index < columns - 1) marginEnd = gap
            })
        }
        // A section with two cards keeps the third slot empty instead of stretching the two:
        // every card in the library is the same square, whatever the group holds.
        for (i in cards.size until columns) {
            row.addView(
                android.view.View(this),
                LinearLayout.LayoutParams(0, 0).apply {
                    weight = 1f
                    if (i < columns - 1) marginEnd = gap
                }
            )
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
                // الأدوات أول حاجة تحت الهيدر: القبلة والهجري والزكاة والختمة والمسبحة والسجل
                // كانت آخر الصفحة ومستخبية ورا سكرولين
                sectionTitle(R.string.lib_group_tools)
                cardRow(
                    Triple(R.drawable.ic_tool_qibla, R.string.tools_qibla) {
                        startActivity(Intent(this, QiblaActivity::class.java))
                    },
                    Triple(R.drawable.ic_tool_calendar, R.string.tools_hijri) {
                        startActivity(Intent(this, HijriActivity::class.java))
                    },
                    Triple(R.drawable.ic_tool_zakat, R.string.tools_zakat) {
                        startActivity(Intent(this, ZakatActivity::class.java))
                    }
                )
                cardRow(
                    Triple(R.drawable.ic_tool_khatma, R.string.khatma_title) {
                        startActivity(Intent(this, KhatmaActivity::class.java))
                    },
                    Triple(R.drawable.ds_adhkar, R.string.tools_tasbih) {
                        startActivity(Intent(this, TasbihActivity::class.java))
                    },
                    Triple(R.drawable.ic_tool_log, R.string.log_title) {
                        startActivity(Intent(this, ReadingLogActivity::class.java))
                    },
                    // SPEC (128): العلامات شاشة مستقلة قابلة للوصول من المكتبة
                    Triple(R.drawable.ds_bookmark, R.string.marks_title) {
                        startActivity(
                            Intent(this, ReadingLogActivity::class.java)
                                .putExtra(ReadingLogActivity.EXTRA_MARKS_ONLY, true)
                        )
                    }
                )

                // SPEC: the library is a grid of small square cards, grouped under clear
                // headings, so a whole section is seen at once instead of scrolled through.
                // صف واحد بتلات كروت متساوية بدل تلات صفوف كل واحد فيه كارت وفراغين:
                // الراديو، الحديث (ببحثه)، والأذكار (بأدعيتها ورقيتها).
                // «القرآن» جواه القرآن فعلًا: المصحف والفهرس والتلاوات
                sectionTitle(R.string.lib_group_quran)
                cardRow(
                    Triple(R.drawable.ds_quran, R.string.mushaf_title) {
                        startActivity(Intent(this, MushafReaderActivity::class.java))
                    },
                    Triple(R.drawable.ds_bookmark, R.string.quran_index_title) {
                        startActivity(Intent(this, QuranActivity::class.java))
                    },
                    Triple(R.drawable.ds_download, R.string.downloads_title) {
                        startActivity(Intent(this, DownloadsActivity::class.java))
                    }
                )
                // «المواسم»: الشهر والإمساكية — مش أدوات عامة ولا تنزيلات
                sectionTitle(R.string.lib_group_seasons)
                cardRow(
                    Triple(R.drawable.ic_tool_calendar, R.string.tools_month) {
                        startActivity(Intent(this, MonthActivity::class.java))
                    },
                    Triple(R.drawable.ds_moon, R.string.lib_row_imsakiyya) {
                        startActivity(Intent(this, ImsakiyyaActivity::class.java))
                    }
                )
                // SPEC (121): الإذاعة قسم لوحده في المكتبة. كانت كارت جوّه «الذكر والحديث»
                // باسم «الإذاعة»، والمستخدم اللي بيدوّر على «راديو» ماكانش بيلاقيها خالص.
                sectionTitle(R.string.lib_group_radio)
                cardRow(
                    Triple(R.drawable.ds_radio, R.string.tools_radio) {
                        startActivity(Intent(this, RadioActivity::class.java))
                    }
                )
                // «الذكر والحديث»: الحديث والأذكار
                sectionTitle(R.string.lib_group_dhikr)
                cardRow(
                    Triple(R.drawable.ds_hadith, R.string.lib_row_hadith) {
                        mode = Mode.BOOKS; build()
                    },
                    Triple(R.drawable.ds_adhkar, R.string.lib_row_adhkar) {
                        mode = Mode.ADHKAR; build()
                    }
                )
                sectionTitle(R.string.lib_group_names)
                cardRow(
                    Triple(R.drawable.ds_asma_99, R.string.lib_row_names) {
                        startActivity(Intent(this, NamesActivity::class.java))
                    },
                    Triple(R.drawable.ds_sunnah, R.string.lib_row_sunnah_books) {
                        startActivity(Intent(this, SunnahActivity::class.java))
                    },
                    // SPEC: the occasions are their own card, not a tail inside "السنن والنوافل".
                    Triple(R.drawable.ds_occasions, R.string.sunnah_occasions) {
                        mode = Mode.OCCASIONS; build()
                    }
                )
                // «السيرة والصحابة»: خمسة كتب نصوص كاملة، كل واحد في شاشته
                sectionTitle(R.string.lib_group_seerah)
                cardRow(
                    Triple(R.drawable.ds_sira, R.string.lib_book_seerah) { openBook(BookActivity.SEERAH) },
                    Triple(R.drawable.ds_prophets, R.string.lib_book_qisas) { openBook(BookActivity.QISAS) },
                    Triple(R.drawable.ds_prophets, R.string.lib_book_sahaba) { openBook(BookActivity.SAHABA) }
                )
                cardRow(
                    Triple(R.drawable.ds_mosque, R.string.lib_book_ummahat) { openBook(BookActivity.UMMAHAT) },
                    Triple(R.drawable.ds_bookmark, R.string.lib_book_kids) { openBook(BookActivity.KIDS) }
                )
                sectionTitle(R.string.lib_group_books)
                cardRow(
                    Triple(R.drawable.ds_quran, R.string.lib_book_tibb) { openBook(BookActivity.TIBB) },
                    Triple(R.drawable.ds_hadith, R.string.lib_book_riyad) { openBook(BookActivity.RIYAD) },
                    Triple(R.drawable.ds_sira, R.string.lib_book_nawawi) { openBook(BookActivity.NAWAWI) }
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
                    row(collection.name, getString(R.string.hadith_count, collection.count)) {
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
                header(collection.name, getString(R.string.hadith_count, collection.count))
                back()
                val marks = com.gprayer.app.core.HadithMarks.all(this).size
                if (marks > 0) row(getString(R.string.marks_title), com.gprayer.app.core.Digits.of(marks)) { showMarks() }
                for (chapter in collection.chapters) {
                    row(chapter.title, getString(R.string.hadith_count, chapter.last - chapter.first + 1)) {
                        openChapter(collection, chapter.id, chapter.title)
                    }
                }
            }

            Mode.ADHKAR -> {
                header(getString(R.string.lib_row_adhkar), getString(R.string.lib_row_adhkar_sub))
                back()
                // SPEC: the duas and the ruqya live inside the adhkar, not beside them on the front.
                row(getString(R.string.lib_row_duas), getString(R.string.lib_hint_duas)) {
                    startActivity(Intent(this, DuasActivity::class.java))
                }
                row(getString(R.string.lib_row_ruqya), getString(R.string.lib_hint_ruqya)) {
                    startActivity(Intent(this, RuqyaActivity::class.java))
                }
                // SPEC: the tasbih is reachable from the adhkar, and the adhkar from the tasbih.
                row(getString(R.string.tools_tasbih), getString(R.string.lib_tool_tasbih_sub)) {
                    startActivity(Intent(this, TasbihActivity::class.java))
                }
                val morning = AdhkarRepository.chapter(this, AdhkarRepository.MORNING_EVENING)
                if (morning != null) {
                    row(morning.title, getString(R.string.adhkar_count, morning.items.size)) {
                        openAdhkar(morning.id, morning.title)
                    }
                }
                for (chapter in AdhkarRepository.chapters(this)) {
                    if (morning != null && chapter.id == morning.id) continue
                    row(chapter.title, getString(R.string.adhkar_count, chapter.items.size)) {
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

            Mode.OCCASIONS -> {
                header(getString(R.string.sunnah_occasions), getString(R.string.lib_hint_sunnah))
                back()
                for (item in SunnahContent.occasions) {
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

    private fun openBook(key: String) {
        startActivity(
            Intent(this, BookActivity::class.java).putExtra(BookActivity.EXTRA_BOOK, key)
        )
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
