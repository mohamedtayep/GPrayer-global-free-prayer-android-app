package com.gprayer.app.ui

import android.content.Intent
import android.os.Bundle
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.BaseAdapter
import android.widget.LinearLayout
import android.widget.ListView
import android.widget.TextView
import com.gprayer.app.R
import com.gprayer.app.core.AdhkarRepository
import com.gprayer.app.core.AppIndex
import com.gprayer.app.core.Fonts
import com.gprayer.app.core.HadithChapter
import com.gprayer.app.core.HadithCollection
import com.gprayer.app.core.HadithRepository
import com.gprayer.app.core.Palette
import com.gprayer.app.core.RecentLog
import com.gprayer.app.core.SunnahContent

/**
 * The library: one page of cards grouped by kind - the books, the remembrances,
 * the sunnah prayers and the tools. Opening a book swaps the page for its
 * chapters, with a way back at the top.
 */
class LibraryActivity : BaseActivity() {

    private enum class Mode { HOME, BUKHARI, MUSLIM, SUNAN, MORNING, HISN, SUNNAH }

    private data class Row(
        val title: String,
        val subtitle: String,
        val badge: String,
        val books: List<Book>? = null,
        val open: () -> Unit = {}
    )

    /** One square in the books grid: the book, how many hadith it holds, and where it opens. */
    private data class Book(val title: String, val count: String, val open: () -> Unit)

    private companion object {
        const val HEADER = "__header"
        const val BACK = "__back"
        const val GRID = "__grid"
    }

    private lateinit var palette: Palette
    private lateinit var list: ListView
    private lateinit var listHint: TextView
    private lateinit var screenTitle: TextView
    private lateinit var screenSub: TextView
    private var mode = Mode.HOME
    private var openCollection: String? = null
    private var rows: List<Row> = emptyList()

    private val sunanKeys = listOf("abudawud", "tirmidhi", "nasai", "ibnmajah")

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_library)
        palette = Palette.of(this)
        applyPaletteToStatusBar()
        list = findViewById(R.id.libraryList)
        listHint = findViewById(R.id.listHint)
        screenTitle = findViewById(R.id.screenTitle)
        screenSub = findViewById(R.id.screenSub)
        Fonts.headline(screenTitle, this)
        Fonts.body(screenSub, this)
        Fonts.body(listHint, this)
        findViewById<com.gprayer.app.ui.views.BottomTabsView>(R.id.bottomTabs).show(BottomNav.LIBRARY)
        list.adapter = Adapter()
        load()
    }

    private fun load() {
        val out = ArrayList<Row>()
        when (mode) {
            Mode.HOME -> {
                screenTitle.text = getString(R.string.library_title)
                screenSub.text = getString(R.string.lib_subtitle)
                listHint.text = ""
                out.add(Row(getString(R.string.lib_section_books), "", HEADER) {})
                val books = ArrayList<Book>()
                for (key in listOf("bukhari", "muslim") + sunanKeys) {
                    val collection = HadithRepository.collection(this, key) ?: continue
                    books.add(Book(collection.name, getString(R.string.hadith_count, collection.count)) {
                        mode = when (key) {
                            "bukhari" -> Mode.BUKHARI
                            "muslim" -> Mode.MUSLIM
                            else -> Mode.SUNAN
                        }
                        openCollection = if (mode == Mode.SUNAN) key else null
                        load()
                        list.setSelection(0)
                    })
                }
                if (books.isNotEmpty()) out.add(Row("", "", GRID, books = books))
                out.add(Row(getString(R.string.lib_section_adhkar), "", HEADER) {})
                val adhkar = ArrayList<Book>()
                val morning = AdhkarRepository.chapter(this, AdhkarRepository.MORNING_EVENING)
                if (morning != null) {
                    adhkar.add(Book(getString(R.string.lib_tab_morning), getString(R.string.adhkar_count, morning.items.size)) {
                        openAdhkar(morning.id, morning.title)
                    })
                }
                val hisn = AdhkarRepository.chapters(this).size
                adhkar.add(Book(getString(R.string.lib_tab_hisn), getString(R.string.index_count_chapters, hisn)) {
                    mode = Mode.HISN
                    load()
                    list.setSelection(0)
                })
                if (adhkar.isNotEmpty()) out.add(Row("", "", GRID, books = adhkar))

                out.add(Row(getString(R.string.lib_section_sunnah), "", HEADER) {})
                out.add(Row("", "", GRID, books = listOf(
                    Book(getString(R.string.lib_tab_sunnah), getString(R.string.lib_hint_sunnah)) {
                        mode = Mode.SUNNAH
                        load()
                        list.setSelection(0)
                    }
                )))

                out.add(Row(getString(R.string.lib_section_tools), "", HEADER) {})
                val tools = toolsRows().map { row -> Book(row.title, row.subtitle) { row.open() } }
                if (tools.isNotEmpty()) out.add(Row("", "", GRID, books = tools))
            }
            Mode.BUKHARI, Mode.MUSLIM -> {
                val key = if (mode == Mode.BUKHARI) "bukhari" else "muslim"
                val collection = HadithRepository.collection(this, key)
                out.add(Row(getString(R.string.lib_back_library), "", BACK) { goHome() })
                if (collection != null) {
                    screenTitle.text = collection.name
                    screenSub.text = getString(R.string.hadith_count, collection.count)
                    listHint.text = getString(R.string.lib_hint_chapter)
                    out.add(Row(getString(R.string.hadith_search_title), getString(R.string.lib_hint_chapter), "") {
                        startActivity(Intent(this, HadithSearchActivity::class.java))
                    })
                    val marks = com.gprayer.app.core.HadithMarks.all(this).size
                    out.add(Row(getString(R.string.marks_title), marks.toString(), "") { showMarks() })
                    out.addAll(chapterRows(collection))
                }
            }
            Mode.SUNAN -> {
                val target = openCollection
                out.add(Row(getString(R.string.lib_back_library), "", BACK) { goHome() })
                if (target == null) {
                    screenTitle.text = getString(R.string.lib_tab_sunan)
                    screenSub.text = getString(R.string.lib_hint_collection)
                    listHint.text = getString(R.string.lib_hint_collection)
                    for (key in sunanKeys) {
                        val collection = HadithRepository.collection(this, key) ?: continue
                        out.add(Row(collection.name, getString(R.string.hadith_count, collection.count), "") {
                            openCollection = key
                            load()
                            list.setSelection(0)
                        })
                    }
                } else {
                    val collection = HadithRepository.collection(this, target)
                    if (collection != null) {
                        screenTitle.text = collection.name
                        screenSub.text = getString(R.string.hadith_count, collection.count)
                        listHint.text = getString(R.string.lib_hint_chapter)
                        out.add(Row(getString(R.string.lib_tab_sunan), "", "") {
                            openCollection = null
                            load()
                            list.setSelection(0)
                        })
                        out.addAll(chapterRows(collection))
                    }
                }
            }
            Mode.MORNING -> {
                screenTitle.text = getString(R.string.lib_tab_morning)
                screenSub.text = getString(R.string.lib_tab_morning)
                listHint.text = getString(R.string.adhkar_source)
                out.add(Row(getString(R.string.lib_back_library), "", BACK) { goHome() })
                val chapter = AdhkarRepository.chapter(this, AdhkarRepository.MORNING_EVENING)
                if (chapter != null) {
                    RecentLog.push(this, RecentLog.Entry(AppIndex.KIND_ADHKAR, "", chapter.id, chapter.title, getString(R.string.lib_tab_morning)))
                    out.add(Row(chapter.title, getString(R.string.adhkar_count, chapter.items.size), "") {
                        openAdhkar(chapter.id, chapter.title)
                    })
                }
            }
            Mode.HISN -> {
                screenTitle.text = getString(R.string.lib_tab_hisn)
                screenSub.text = getString(R.string.lib_hint_chapter)
                listHint.text = getString(R.string.adhkar_source)
                out.add(Row(getString(R.string.lib_back_library), "", BACK) { goHome() })
                for (chapter in AdhkarRepository.chapters(this)) {
                    out.add(Row(chapter.title, getString(R.string.adhkar_source), "") {
                        openAdhkar(chapter.id, chapter.title)
                    })
                }
            }
            Mode.SUNNAH -> {
                screenTitle.text = getString(R.string.lib_tab_sunnah)
                screenSub.text = getString(R.string.lib_hint_sunnah)
                listHint.text = SunnahContent.DISCLAIMER
                out.add(Row(getString(R.string.lib_back_library), "", BACK) { goHome() })
                for (item in SunnahContent.nawafil) {
                    out.add(Row(item.title, item.time, "") {
                        showSunnah(item.title, item.rakats, item.time, item.note, item.source)
                    })
                }
                for (item in SunnahContent.occasions) {
                    out.add(Row(item.title, item.time, "") {
                        showSunnah(item.title, item.rakats, item.time, item.note, item.source)
                    })
                }
            }
        }
        rows = out
        (list.adapter as Adapter).notifyDataSetChanged()
    }

    private fun goHome() {
        mode = Mode.HOME
        openCollection = null
        load()
        list.setSelection(0)
    }

    /** The tools that used to live on their own screen, kept here so nothing is lost. */
    private fun toolsRows(): List<Row> = listOf(
        Row(getString(R.string.tools_quran), getString(R.string.index_screen_quran_sub), "") {
            startActivity(Intent(this, QuranActivity::class.java))
        },
        Row(getString(R.string.tools_names), "", "") {
            startActivity(Intent(this, NamesActivity::class.java))
        },
        Row(getString(R.string.tools_radio), "", "") {
            startActivity(Intent(this, RadioActivity::class.java))
        },
        Row(getString(R.string.tools_tasbih), "", "") {
            startActivity(Intent(this, TasbihActivity::class.java))
        },
        Row(getString(R.string.tools_iqama), "", "") {
            startActivity(Intent(this, IqamaActivity::class.java))
        },
        Row(getString(R.string.tools_qibla), "", "") {
            startActivity(Intent(this, QiblaActivity::class.java))
        },
        Row(getString(R.string.tools_month), "", "") {
            startActivity(Intent(this, MonthActivity::class.java))
        },
        Row(getString(R.string.tools_hijri), "", "") {
            startActivity(Intent(this, HijriActivity::class.java))
        },
        Row(getString(R.string.tools_zakat), "", "") {
            startActivity(Intent(this, ZakatActivity::class.java))
        },
    )

    private fun chapterRows(collection: HadithCollection): List<Row> =
        collection.chapters.map { chapter ->
            Row(chapter.title, getString(R.string.hadith_count, chapter.last - chapter.first + 1), "") {
                RecentLog.push(
                    this,
                    RecentLog.Entry(AppIndex.KIND_HADITH, collection.key, chapter.id, chapter.title, collection.name)
                )
                startActivity(
                    Intent(this, HadithChapterActivity::class.java)
                        .putExtra(HadithChapterActivity.EXTRA_KEY, collection.key)
                        .putExtra(HadithChapterActivity.EXTRA_CHAPTER, chapter.id)
                        .putExtra(HadithChapterActivity.EXTRA_TITLE, chapter.title)
                )
            }
        }

    private fun showMarks() {
        val marks = com.gprayer.app.core.HadithMarks.all(this)
        if (marks.isEmpty()) {
            android.widget.Toast.makeText(this, R.string.marks_empty, android.widget.Toast.LENGTH_SHORT).show()
            return
        }
        val labels = marks.map { "${it.collection} · ${it.number}" }.toTypedArray()
        android.app.AlertDialog.Builder(this)
            .setTitle(R.string.marks_title)
            .setItems(labels) { _, which ->
                val mark = marks[which]
                val collection = HadithRepository.collection(this, mark.collection)
                val rows = HadithRepository.hadiths(this, mark.collection, mark.chapter)
                val text = rows.firstOrNull { it.first == mark.number }?.second ?: mark.preview
                HadithSheet.show(
                    this,
                    palette,
                    mark.collection,
                    collection?.name.orEmpty(),
                    mark.chapter,
                    mark.number,
                    text
                )
            }
            .show()
    }

    private fun openAdhkar(id: Int, title: String) {
        RecentLog.push(this, RecentLog.Entry(AppIndex.KIND_ADHKAR, "", id, title, getString(R.string.lib_tab_hisn)))
        startActivity(
            Intent(this, AdhkarChapterActivity::class.java)
                .putExtra(AdhkarChapterActivity.EXTRA_ID, id)
                .putExtra(AdhkarChapterActivity.EXTRA_TITLE, title)
        )
    }

    private fun showSunnah(title: String, rakats: String, time: String, note: String, source: String) {
        val body = buildString {
            append(rakats)
            append("\n\n")
            append(time)
            if (note.isNotBlank()) {
                append("\n\n")
                append(note)
            }
            append("\n\n")
            append(getString(R.string.hadith_source, source))
        }
        android.app.AlertDialog.Builder(this)
            .setTitle(title)
            .setMessage(body)
            .setPositiveButton(R.string.close, null)
            .show()
    }

    /** The books as small squares: three across on a phone, two when the screen is narrow. */
    private fun booksGrid(books: List<Book>, density: Float): View {
        val outer = LinearLayout(this)
        outer.orientation = LinearLayout.VERTICAL
        outer.setPadding((14 * density).toInt(), (5 * density).toInt(), (14 * density).toInt(), (5 * density).toInt())
        outer.layoutParams = android.widget.AbsListView.LayoutParams(
            android.widget.AbsListView.LayoutParams.MATCH_PARENT,
            android.widget.AbsListView.LayoutParams.WRAP_CONTENT
        )
        val columns = if (resources.configuration.screenWidthDp >= 340) 3 else 2
        var index = 0
        var line = 0
        while (index < books.size) {
            val row = LinearLayout(this)
            row.orientation = LinearLayout.HORIZONTAL
            for (column in 0 until columns) {
                val book = books.getOrNull(index + column)
                if (book == null) {
                    row.addView(View(this), LinearLayout.LayoutParams(0, 1, 1f))
                    continue
                }
                val cell = com.gprayer.app.ui.views.SquareLayout(this)
                cell.orientation = LinearLayout.VERTICAL
                cell.gravity = Gravity.CENTER
                cell.setBackgroundResource(R.drawable.card_bg)
                cell.setPadding((6 * density).toInt(), (8 * density).toInt(), (6 * density).toInt(), (8 * density).toInt())
                cell.isClickable = true
                cell.isFocusable = true
                cell.setOnClickListener { book.open() }

                val name = TextView(this@LibraryActivity)
                name.text = book.title
                name.textSize = 13.5f
                name.maxLines = 2
                name.gravity = Gravity.CENTER
                name.ellipsize = android.text.TextUtils.TruncateAt.END
                name.setTextColor(palette.text)
                name.typeface = Fonts.bold(this@LibraryActivity)
                cell.addView(name)

                val count = TextView(this@LibraryActivity)
                count.text = book.count
                count.textSize = 10.5f
                count.gravity = Gravity.CENTER
                count.maxLines = 1
                count.setTextColor(palette.muted)
                count.typeface = Fonts.regular(this@LibraryActivity)
                count.layoutParams = LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.WRAP_CONTENT,
                    LinearLayout.LayoutParams.WRAP_CONTENT
                ).apply { topMargin = (3 * density).toInt() }
                cell.addView(count)

                val params = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
                if (column > 0) params.marginStart = (10 * density).toInt()
                row.addView(cell, params)
            }
            val params = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            )
            if (line > 0) params.topMargin = (10 * density).toInt()
            outer.addView(row, params)
            index += columns
            line++
        }
        return outer
    }

    private inner class Adapter : BaseAdapter() {
        override fun getCount(): Int = rows.size
        override fun getItem(position: Int): Any = rows[position]
        override fun getItemId(position: Int): Long = position.toLong()

        override fun getView(position: Int, convertView: View?, parent: ViewGroup?): View {
            val row = rows[position]
            val density = resources.displayMetrics.density
            if (row.books != null) return booksGrid(row.books, density)
            if (row.badge == HEADER) {
                val head = TextView(this@LibraryActivity)
                head.text = row.title
                head.textSize = 13f
                head.setTextColor(palette.gold)
                head.typeface = Fonts.bold(this@LibraryActivity)
                head.setPadding((22 * density).toInt(), (18 * density).toInt(), (22 * density).toInt(), (8 * density).toInt())
                return head
            }

            val wrapper = LinearLayout(this@LibraryActivity)
            wrapper.orientation = LinearLayout.VERTICAL
            wrapper.setPadding((14 * density).toInt(), (5 * density).toInt(), (14 * density).toInt(), (5 * density).toInt())
            wrapper.layoutParams = android.widget.AbsListView.LayoutParams(
                android.widget.AbsListView.LayoutParams.MATCH_PARENT,
                android.widget.AbsListView.LayoutParams.WRAP_CONTENT
            )

            val card = LinearLayout(this@LibraryActivity)
            card.orientation = LinearLayout.HORIZONTAL
            card.gravity = Gravity.CENTER_VERTICAL
            card.setBackgroundResource(R.drawable.card_bg)
            card.minimumHeight = (64 * density).toInt()
            card.setPadding((18 * density).toInt(), (14 * density).toInt(), (18 * density).toInt(), (14 * density).toInt())
            card.layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            )

            val texts = LinearLayout(this@LibraryActivity)
            texts.orientation = LinearLayout.VERTICAL
            texts.layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)

            val title = TextView(this@LibraryActivity)
            title.text = row.title
            title.textSize = 15.5f
            title.setTextColor(if (row.badge == BACK) palette.gold else palette.text)
            title.typeface = Fonts.bold(this@LibraryActivity)
            texts.addView(title)

            if (row.subtitle.isNotBlank()) {
                val sub = TextView(this@LibraryActivity)
                sub.text = row.subtitle
                sub.textSize = 11.5f
                sub.maxLines = 2
                sub.ellipsize = android.text.TextUtils.TruncateAt.END
                sub.setTextColor(palette.muted)
                sub.typeface = Fonts.regular(this@LibraryActivity)
                sub.layoutParams = LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.WRAP_CONTENT,
                    LinearLayout.LayoutParams.WRAP_CONTENT
                ).apply { topMargin = (2 * density).toInt() }
                texts.addView(sub)
            }
            card.addView(texts)

            if (row.badge.isNotBlank() && row.badge != BACK) {
                val badge = TextView(this@LibraryActivity)
                badge.text = row.badge
                badge.textSize = 11f
                badge.setTextColor(palette.gold)
                badge.typeface = Fonts.regular(this@LibraryActivity)
                badge.layoutParams = LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.WRAP_CONTENT,
                    LinearLayout.LayoutParams.WRAP_CONTENT
                ).apply { marginStart = (10 * density).toInt() }
                card.addView(badge)
            }

            wrapper.addView(card)
            wrapper.isClickable = true
            wrapper.setOnClickListener { row.open() }
            return wrapper
        }
    }
}
