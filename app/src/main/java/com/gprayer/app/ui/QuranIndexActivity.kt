package com.gprayer.app.ui

import android.content.Intent
import android.os.Bundle
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.BaseAdapter
import android.widget.ImageButton
import android.widget.LinearLayout
import android.widget.ListView
import android.widget.TextView
import com.gprayer.app.R
import com.gprayer.app.core.Fonts
import com.gprayer.app.core.Palette
import com.gprayer.app.core.Prefs
import com.gprayer.app.core.QuranMeta
import com.gprayer.app.core.QuranRepository

/** Surahs, juz and pages: the navigation index, available while reading. */
class QuranIndexActivity : BaseActivity() {

    private lateinit var palette: Palette
    private lateinit var list: ListView
    private lateinit var tabSurahs: TextView
    private lateinit var tabJuz: TextView
    private lateinit var tabPages: TextView
    private lateinit var tabMarks: TextView
    private var mode = 0 // 0 surahs, 1 juz, 2 pages, 3 my marks
    private var query = ""

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_quran_index)
        palette = Palette.of(this)
        applyPaletteToStatusBar()
        list = findViewById(R.id.indexList)
        tabSurahs = findViewById(R.id.tabSurahs)
        tabJuz = findViewById(R.id.tabJuz)
        tabPages = findViewById(R.id.tabPages)
        tabMarks = findViewById(R.id.tabMarks)
        listOf(tabSurahs, tabJuz, tabPages, tabMarks).forEach { Fonts.body(it, this, true) }
        findViewById<ImageButton>(R.id.btnBack).apply {
            setColorFilter(palette.text)
            setOnClickListener { finish() }
        }
        Fonts.headline(findViewById(R.id.screenTitle), this)

        // SPEC: the riwaya switch sits in the index — hafs and shubah are the same 6236 verses
        // in the same order, so the reader, the marks and the pages all stay where they are.
        val riwayaRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(18f), 0, dp(18f), dp(8f))
        }
        for ((key, labelRes) in listOf("hafs" to R.string.riwaya_hafs, "shubah" to R.string.riwaya_shubah)) {
            val chip = TextView(this).apply {
                text = getString(labelRes)
                textSize = 12.5f
                gravity = Gravity.CENTER
                setPadding(dp(12f), dp(7f), dp(12f), dp(7f))
                background = androidx.core.content.ContextCompat.getDrawable(this@QuranIndexActivity, R.drawable.chip_bg)
                setTextColor(if (Prefs.quranRiwaya == key) palette.gold else palette.muted)
                Fonts.body(this, this@QuranIndexActivity, true)
                setOnClickListener {
                    Prefs.quranRiwaya = key
                    recreate()
                }
            }
            val lp = LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT)
            if (key == "shubah") lp.marginStart = dp(8f)
            riwayaRow.addView(chip, lp)
        }
        val riwayaTabsRow = findViewById<View>(R.id.tabSurahs).parent as ViewGroup
        val riwayaHolder = riwayaTabsRow.parent as ViewGroup
        riwayaHolder.addView(riwayaRow, riwayaHolder.indexOfChild(riwayaTabsRow))

        tabSurahs.setOnClickListener { mode = 0; query = ""; update(); list.adapter = SurahAdapter() }
        tabJuz.setOnClickListener { mode = 1; update(); list.adapter = JuzAdapter() }
        tabPages.setOnClickListener { mode = 2; update(); list.adapter = PageAdapter() }
        tabMarks.setOnClickListener { mode = 3; update(); list.adapter = MarksAdapter() }
        update()

        list.adapter = SurahAdapter()

        // SPEC: wave 1 — search the index by name or by number, from the same screen.
        val search = android.widget.EditText(this).apply {
            hint = getString(R.string.index_search_hint)
            textSize = 14f
            setSingleLine()
            setTextColor(palette.text)
            setHintTextColor(palette.muted)
            textDirection = View.TEXT_DIRECTION_RTL
            setPadding(dp(12f), dp(10f), dp(12f), dp(10f))
            background = androidx.core.content.ContextCompat.getDrawable(this@QuranIndexActivity, R.drawable.chip_bg)
            val lp = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT)
            lp.marginStart = dp(18f)
            lp.marginEnd = dp(18f)
            lp.bottomMargin = dp(8f)
            layoutParams = lp
            addTextChangedListener(object : android.text.TextWatcher {
                override fun afterTextChanged(editable: android.text.Editable?) {
                    query = editable?.toString()?.trim().orEmpty()
                    // SPEC: the field searches the surah list, so typing in another tab moves
                    // to that tab instead of leaving a result list mapped to the wrong index.
                    if (query.isNotBlank() && mode != 0) {
                        mode = 0
                        update()
                    }
                    list.adapter = if (query.isBlank()) adapterForMode() else SearchAdapter()
                }
                override fun beforeTextChanged(s: CharSequence?, a: Int, b: Int, c: Int) {}
                override fun onTextChanged(s: CharSequence?, a: Int, b: Int, c: Int) {}
            })
        }
        // The tabs sit inside their own row; the field goes above that row, never below the list.
        val tabsRow = findViewById<View>(R.id.tabSurahs).parent as ViewGroup
        val holder = tabsRow.parent as ViewGroup
        holder.addView(search, holder.indexOfChild(tabsRow))
        list.setOnItemClickListener { _, _, position, _ ->
            // The marks tab builds its own rows, each with its own click.
            if (mode == 3) return@setOnItemClickListener
            val target = when (mode) {
                0 -> position + 1 to 1
                1 -> QuranRepository.juzStart(position + 1)
                else -> QuranMeta.pageSurah[position] to QuranMeta.pageAyah[position]
            }
            val page = if (mode == 2) position + 1
            else com.gprayer.app.core.QuranPages.pageOf(this, target.first, target.second)
            startActivity(
                Intent(this, QuranReaderActivity::class.java)
                    .putExtra(QuranReaderActivity.EXTRA_SURAH, target.first)
                    .putExtra(QuranReaderActivity.EXTRA_AYAH, target.second)
                    .putExtra(QuranReaderActivity.EXTRA_PAGE, page)
            )
            // SPEC: the index stays in the back stack. Finishing it here made every return from
            // the reader rebuild 114 rows from scratch, which is the black frame the reader saw.
        }
    }

    private fun update() {
        tabSurahs.setTextColor(if (mode == 0) palette.gold else palette.muted)
        tabJuz.setTextColor(if (mode == 1) palette.gold else palette.muted)
        tabPages.setTextColor(if (mode == 2) palette.gold else palette.muted)
        tabMarks.setTextColor(if (mode == 3) palette.gold else palette.muted)
    }

    private fun adapterForMode(): BaseAdapter = when (mode) {
        1 -> JuzAdapter()
        2 -> PageAdapter()
        3 -> MarksAdapter()
        else -> SurahAdapter()
    }

    private fun dp(value: Float): Int = (value * resources.displayMetrics.density).toInt()

    private fun row(title: String, meta: String, titleSize: Float = 17f): View {
        val container = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(18f), dp(13f), dp(18f), dp(13f))
        }
        container.addView(TextView(this).apply {
            text = title
            textSize = titleSize
            setTextColor(palette.text)
            Fonts.body(this, this@QuranIndexActivity, true)
        }, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        container.addView(TextView(this).apply {
            text = meta
            textSize = 12f
            setTextColor(palette.muted)
            setPadding(dp(10f), 0, 0, 0)
            Fonts.body(this, this@QuranIndexActivity)
        })
        return container
    }

    /** The surahs that match what was typed: by name, or by their number. */
    private fun matches(): List<Int> {
        val q = query
        if (q.isBlank()) return emptyList()
        val digits = com.gprayer.app.core.Digits.of(q).filter { it.isDigit() }
        return (1..QuranMeta.SURAH_COUNT).filter { surah ->
            QuranMeta.names[surah - 1].contains(q) || (digits.isNotEmpty() && digits.toIntOrNull() == surah)
        }
    }

    private inner class SearchAdapter : BaseAdapter() {
        private val hits = matches()

        override fun getCount(): Int = hits.size
        override fun getItem(position: Int): Any = hits[position]
        override fun getItemId(position: Int): Long = hits[position].toLong()

        override fun getView(position: Int, convertView: View?, parent: ViewGroup?): View {
            val surah = hits[position]
            val page = com.gprayer.app.core.QuranPages.pageOf(this@QuranIndexActivity, surah, 1)
            val row = row(
                QuranMeta.names[surah - 1],
                getString(R.string.index_surah_meta, com.gprayer.app.core.Digits.of(surah), com.gprayer.app.core.Digits.of(page))
            )
            row.setOnClickListener { openSurah(surah) }
            return row
        }
    }

    /** The printed index: all 114 surahs in four columns, no scrolling. */
    /**
     * SPEC: the surahs are a table, not a grid of numbers — one row per surah, the name on one
     * side and the page it opens on the other, under the two column headings. The page number
     * is what a reader looks for when someone says "page ٢٥٤".
     */
    private inner class SurahAdapter : BaseAdapter() {
        override fun getCount(): Int = QuranMeta.SURAH_COUNT + 1
        override fun getItem(position: Int): Any = position
        override fun getItemId(position: Int): Long = position.toLong()

        override fun getView(position: Int, convertView: View?, parent: ViewGroup?): View {
            if (position == 0) {
                val head = LinearLayout(this@QuranIndexActivity).apply {
                    orientation = LinearLayout.HORIZONTAL
                    setPadding(dp(18f), dp(4f), dp(18f), dp(8f))
                }
                head.addView(cellText(getString(R.string.index_col_surah), palette.gold, 12.5f, true),
                    LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
                head.addView(cellText(getString(R.string.index_col_page), palette.gold, 12.5f, true),
                    LinearLayout.LayoutParams(dp(64f), ViewGroup.LayoutParams.WRAP_CONTENT))
                return head
            }
            val surah = position
            val page = com.gprayer.app.core.QuranPages.pageOf(this@QuranIndexActivity, surah, 1)
            val row = LinearLayout(this@QuranIndexActivity).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                setPadding(dp(18f), dp(12f), dp(18f), dp(12f))
                background = androidx.core.content.ContextCompat.getDrawable(
                    this@QuranIndexActivity, R.drawable.row_bottom_border
                )
                isClickable = true
                setOnClickListener { openSurah(surah) }
            }
            row.addView(cellText(QuranMeta.names[surah - 1], palette.text, 15f, false),
                LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
            row.addView(cellText(com.gprayer.app.core.Digits.of(page), palette.muted, 13f, false),
                LinearLayout.LayoutParams(dp(64f), ViewGroup.LayoutParams.WRAP_CONTENT))
            return row
        }

        private fun cellText(text: String, color: Int, size: Float, bold: Boolean): TextView =
            TextView(this@QuranIndexActivity).apply {
                this.text = text
                textSize = size
                setTextColor(color)
                if (bold) typeface = Fonts.bold(this@QuranIndexActivity)
                else Fonts.body(this, this@QuranIndexActivity)
            }
    }

    private fun sectionHeader(text: String): View = TextView(this).apply {
        this.text = text
        textSize = 12.5f
        setTextColor(palette.gold)
        typeface = Fonts.bold(this@QuranIndexActivity)
        setPadding(dp(18f), dp(16f), dp(18f), dp(6f))
    }

    private fun hintRow(text: String): View = TextView(this).apply {
        this.text = text
        textSize = 12f
        setTextColor(palette.muted)
        Fonts.body(this, this@QuranIndexActivity)
        setPadding(dp(18f), dp(6f), dp(18f), dp(10f))
    }

    /** A note is two lines: where the verse is, then what was written about it. */
    private fun noteRow(where: String, body: String): View {
        val column = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(18f), dp(11f), dp(18f), dp(11f))
        }
        column.addView(TextView(this).apply {
            text = where
            textSize = 12f
            setTextColor(palette.muted)
            Fonts.body(this, this@QuranIndexActivity)
        })
        column.addView(TextView(this).apply {
            text = body
            textSize = 14.5f
            maxLines = 2
            ellipsize = android.text.TextUtils.TruncateAt.END
            setTextColor(palette.text)
            Fonts.body(this, this@QuranIndexActivity)
        })
        return column
    }

    private fun openAt(surah: Int, ayah: Int) {
        val page = com.gprayer.app.core.QuranPages.pageOf(this, surah, ayah)
        startActivity(
            Intent(this, QuranReaderActivity::class.java)
                .putExtra(QuranReaderActivity.EXTRA_SURAH, surah)
                .putExtra(QuranReaderActivity.EXTRA_AYAH, ayah)
                .putExtra(QuranReaderActivity.EXTRA_PAGE, page)
        )
        // SPEC: the index stays in the back stack, so coming back from the reader is instant.
    }

    private fun labelRes(key: String): Int = when (key) {
        "break" -> R.string.mark_break
        "tadabbur" -> R.string.mark_tadabbur
        "wird" -> R.string.mark_wird
        "murajaa" -> R.string.mark_murajaa
        else -> 0
    }

    /**
     * SPEC: one tab holds the marks, the notes and the references. The reading break is a
     * mark like any other here, shown with its own name, so it lives in the same list.
     */
    private inner class MarksAdapter : BaseAdapter() {
        private val marks = com.gprayer.app.core.ReadingHistory.marks(this@QuranIndexActivity)
            .sortedWith(compareBy({ it.surah }, { it.ayah }))
        private val notes = com.gprayer.app.core.AyahNotes.all(this@QuranIndexActivity)
        private val sources = com.gprayer.app.core.Sources.groups(this@QuranIndexActivity)
        private val rows: List<View> by lazy { build() }

        private fun build(): List<View> {
            val out = ArrayList<View>()
            out.add(sectionHeader(getString(R.string.index_marks_header)))
            if (marks.isEmpty()) out.add(hintRow(getString(R.string.index_marks_empty)))
            for (mark in marks) {
                val page = com.gprayer.app.core.QuranPages.pageOf(this@QuranIndexActivity, mark.surah, mark.ayah)
                val where = QuranMeta.names[mark.surah - 1] + " · " + com.gprayer.app.core.Digits.of(mark.ayah)
                val labelId = labelRes(mark.label)
                val label = if (labelId != 0) getString(labelId) else getString(R.string.index_mark_plain)
                val row = row(where, label + " · " + getString(R.string.index_mark_meta, com.gprayer.app.core.Digits.of(page)))
                // A coloured bullet, the same colour the mark carries in the reader.
                val bullet = TextView(this@QuranIndexActivity).apply {
                    text = "●"
                    textSize = 11f
                    setTextColor(mark.color)
                    setPadding(0, 0, dp(8f), 0)
                }
                (row as LinearLayout).addView(
                    bullet, 0,
                    LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT)
                )
                row.setOnClickListener { openAt(mark.surah, mark.ayah) }
                row.setOnLongClickListener {
                    com.gprayer.app.core.ReadingHistory.removeMark(this@QuranIndexActivity, mark.surah, mark.ayah)
                    android.widget.Toast.makeText(this@QuranIndexActivity, R.string.index_mark_removed, android.widget.Toast.LENGTH_SHORT).show()
                    list.adapter = MarksAdapter()
                    true
                }
                out.add(row)
            }

            out.add(sectionHeader(getString(R.string.index_notes_header)))
            if (notes.isEmpty()) out.add(hintRow(getString(R.string.index_notes_empty)))
            for (note in notes) {
                val where = QuranMeta.names[note.surah - 1] + " · " + com.gprayer.app.core.Digits.of(note.ayah)
                val view = noteRow(where, note.text)
                view.setOnClickListener { openAt(note.surah, note.ayah) }
                out.add(view)
            }

            out.add(sectionHeader(getString(R.string.index_refs_header)))
            for (group in sources) {
                out.add(hintRow(group.title))
                for (source in group.rows) {
                    val view = row(source.name, source.licence, 15f)
                    if (source.url.isNotBlank()) {
                        view.setOnClickListener {
                            try {
                                startActivity(Intent(Intent.ACTION_VIEW, android.net.Uri.parse(source.url)))
                            } catch (e: Exception) {
                                android.widget.Toast.makeText(this@QuranIndexActivity, R.string.error_generic, android.widget.Toast.LENGTH_SHORT).show()
                            }
                        }
                    }
                    out.add(view)
                }
            }
            return out
        }

        override fun getCount(): Int = rows.size
        override fun getItem(position: Int): Any = rows[position]
        override fun getItemId(position: Int): Long = position.toLong()
        override fun getView(position: Int, convertView: View?, parent: ViewGroup?): View {
            // The rows are built once; a ListView asks for the same row more than once, and a
            // view that still has its old parent makes addView throw — which reads to the user
            // as "the marks tab throws me back to the index".
            val view = rows[position]
            (view.parent as? ViewGroup)?.removeView(view)
            return view
        }
        override fun isEnabled(position: Int): Boolean = rows[position].hasOnClickListeners()
    }

    private fun openSurah(surah: Int) {
        val page = com.gprayer.app.core.QuranPages.pageOf(this, surah, 1)
        startActivity(
            Intent(this, QuranReaderActivity::class.java)
                .putExtra(QuranReaderActivity.EXTRA_SURAH, surah)
                .putExtra(QuranReaderActivity.EXTRA_AYAH, 1)
                .putExtra(QuranReaderActivity.EXTRA_PAGE, page)
        )
        // SPEC: the index stays in the back stack, so coming back from the reader is instant.
    }

    private inner class JuzAdapter : BaseAdapter() {
        override fun getCount(): Int = QuranMeta.JUZ_COUNT
        override fun getItem(position: Int): Any = position
        override fun getItemId(position: Int): Long = position.toLong()
        override fun getView(position: Int, convertView: View?, parent: ViewGroup?): View {
            val (surah, ayah) = QuranRepository.juzStart(position + 1)
            return row(getString(R.string.juz_label, position + 1), QuranMeta.names[surah - 1] + " · " + ayah)
        }
    }

    private inner class PageAdapter : BaseAdapter() {
        override fun getCount(): Int = QuranMeta.PAGE_COUNT
        override fun getItem(position: Int): Any = position
        override fun getItemId(position: Int): Long = position.toLong()
        override fun getView(position: Int, convertView: View?, parent: ViewGroup?): View {
            val surah = QuranMeta.pageSurah[position]
            val ayah = QuranMeta.pageAyah[position]
            return row(getString(R.string.page_label, position + 1), QuranMeta.names[surah - 1] + " · " + ayah, 16f)
        }
    }
}
