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

/**
 * The Quran index: surahs, juz, pages and the reader's own marks, on one screen.
 *
 * SPEC: this is the only index in the app. The library's Quran card and the Quran tab both open
 * the reader, and the index is reached from the reader itself — one door, one screen, one set of
 * tabs. It is opened on top of the reader, so back returns to the page you were reading.
 */
class QuranActivity : BaseActivity() {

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
        Fonts.title(findViewById(R.id.screenTitle), this)
        // Kept from the old index: the reading log stays one tap from the index.
        findViewById<View>(R.id.btnLog)?.setOnClickListener {
            startActivity(Intent(this@QuranActivity, ReadingLogActivity::class.java))
        }

        // SPEC: one riwaya only — Hafs. No control is shown for a text the app does not ship.
        tabSurahs.setOnClickListener { mode = 0; query = ""; update(); list.adapter = SurahAdapter() }
        tabJuz.setOnClickListener { mode = 1; update(); list.adapter = JuzAdapter() }
        tabPages.setOnClickListener { mode = 2; update(); list.adapter = PageAdapter() }
        tabMarks.setOnClickListener { mode = 3; update(); list.adapter = MarksAdapter() }
        update()

        list.adapter = SurahAdapter()
        // SPEC: the user's decision (19 Dec) - the table fills the screen: the rows are measured
        // from the list's own height, so a hundred surahs are not a small block at the top.
        list.addOnLayoutChangeListener { _, _, top, _, bottom, _, oldTop, _, oldBottom ->
            if (bottom - top == oldBottom - oldTop && rowHeight != 0) return@addOnLayoutChangeListener
            val rows = ((list.adapter as? android.widget.Adapter)?.count ?: 0).coerceAtLeast(1)
            rowHeight = ((bottom - top) / rows).coerceIn(dp(20f), dp(44f))
            (list.adapter as? android.widget.BaseAdapter)?.notifyDataSetChanged()
        }

        // SPEC: wave 1 — search the index by name or by number, from the same screen.
        val search = android.widget.EditText(this).apply {
            hint = getString(R.string.index_search_hint)
            textSize = 14f
            setSingleLine()
            setTextColor(palette.text)
            setHintTextColor(palette.muted)
            textDirection = View.TEXT_DIRECTION_RTL
            setPadding(dp(12f), dp(10f), dp(12f), dp(10f))
            background = androidx.core.content.ContextCompat.getDrawable(this@QuranActivity, R.drawable.chip_bg)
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
            // The marks tab and the juz tab build their own rows, each with its own click.
            if (mode == 1 || mode == 3) return@setOnItemClickListener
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
            Fonts.body(this, this@QuranActivity, true)
        }, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        container.addView(TextView(this).apply {
            text = meta
            textSize = 12f
            setTextColor(palette.muted)
            setPadding(dp(10f), 0, 0, 0)
            Fonts.body(this, this@QuranActivity)
        })
        return container
    }

    /**
     * The surahs that match what was typed: by name, or by their number. Outside Arabic the row
     * shows the Latin name, so the search matches that in any case — and still matches the
     * Arabic name, which is how most readers know the surah whatever the screen says.
     */
    private fun matches(): List<Int> {
        val q = query
        if (q.isBlank()) return emptyList()
        val digits = com.gprayer.app.core.Digits.of(q).filter { it.isDigit() }
        return (1..QuranMeta.SURAH_COUNT).filter { surah ->
            QuranMeta.name(surah).contains(q, ignoreCase = true) ||
                QuranMeta.names[surah - 1].contains(q) ||
                (digits.isNotEmpty() && digits.toIntOrNull() == surah)
        }
    }

    private inner class SearchAdapter : BaseAdapter() {
        private val hits = matches()

        override fun getCount(): Int = hits.size
        override fun getItem(position: Int): Any = hits[position]
        override fun getItemId(position: Int): Long = hits[position].toLong()

        override fun getView(position: Int, convertView: View?, parent: ViewGroup?): View {
            val surah = hits[position]
            val page = com.gprayer.app.core.QuranPages.pageOf(this@QuranActivity, surah, 1)
            val row = row(
                QuranMeta.name(surah),
                getString(R.string.index_surah_meta, com.gprayer.app.core.Digits.of(surah), com.gprayer.app.core.Digits.of(page))
            )
            row.setOnClickListener { openSurah(surah) }
            return row
        }
    }

    /**
     * SPEC: the user's decision (19 Dec) - the whole index on one screen the way the printed
     * mushaf carries it: four surahs to a line, twenty-nine lines, and no page number to hunt.
     */
    private inner class SurahAdapter : BaseAdapter() {
        private val columns = 4

        override fun getCount(): Int = (QuranMeta.SURAH_COUNT + columns - 1) / columns
        override fun getItem(position: Int): Any = position
        override fun getItemId(position: Int): Long = position.toLong()

        override fun getView(position: Int, convertView: View?, parent: ViewGroup?): View {
            val cells = ArrayList<Pair<View, (() -> Unit)?>>(columns)
            for (column in 0 until columns) {
                val surah = position * columns + column + 1
                if (surah > QuranMeta.SURAH_COUNT) {
                    cells.add(Pair(View(this@QuranActivity), null))
                } else {
                    cells.add(
                        Pair(numberedCell(surah, QuranMeta.name(surah)), { openSurah(surah) })
                    )
                }
            }
            return gridRow(cells, columns)
        }
    }

    /** The height the rows are given so the table fills the list instead of hugging the top. */
    private var rowHeight = 0


    /**
     * SPEC: the user's decision (19 Dec) - the number is a mark of its own, not a run of the
     * name's text: one ring, one size, one alignment for every surah and every juz. It used to be
     * a smaller copy of the name's own letters, which read as a number glued to the word.
     */
    private fun numberedCell(number: Int, name: String): View {
        val height = if (rowHeight > 0) rowHeight else dp(22f)
        val cell = LinearLayout(this)
        cell.orientation = LinearLayout.HORIZONTAL
        // The ring sits at the cell's own edge, so the rings line up down every column instead
        // of drifting with the length of each name.
        cell.gravity = Gravity.CENTER_VERTICAL or Gravity.START
        val ring = (height - dp(2f)).coerceIn(dp(18f), dp(24f))
        cell.addView(badge(number), LinearLayout.LayoutParams(ring, ring))
        val label = TextView(this)
        label.text = name
        label.textSize = if (height >= dp(30f)) 13f else 11.5f
        label.maxLines = 1
        label.ellipsize = android.text.TextUtils.TruncateAt.END
        label.setTextColor(palette.text)
        label.gravity = Gravity.CENTER_VERTICAL or Gravity.START
        Fonts.body(label, this)
        cell.addView(
            label,
            LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, 1f).apply {
                marginStart = dp(4f)
            }
        )
        return cell
    }

    /** The ring: a gold circle with the number in the page's ink, dead centre. */
    private fun badge(number: Int): TextView = TextView(this).apply {
        text = com.gprayer.app.core.Digits.of(number)
        textSize = 11f
        gravity = Gravity.CENTER
        includeFontPadding = false
        maxLines = 1
        // SPEC: the ring is the gold and the number is the ink: the mark never has to carry the
        // letters too, which is what kept three-digit numbers inside a circle that was too small.
        setTextColor(palette.text)
        typeface = Fonts.bold(this@QuranActivity)
        background = android.graphics.drawable.GradientDrawable().apply {
            shape = android.graphics.drawable.GradientDrawable.OVAL
            setColor(0x00000000)
            setStroke(dp(1.2f).coerceAtLeast(1), palette.gold)
        }
    }

    /** One line of the index table: equal cells, each a tap away from its place. */
    private fun gridRow(cells: List<Pair<View, (() -> Unit)?>>, columns: Int): View {
        val line = LinearLayout(this)
        line.orientation = LinearLayout.HORIZONTAL
        line.setPadding(dp(6f), 0, dp(6f), 0)
        for (index in 0 until columns) {
            val entry = cells.getOrNull(index)
            val cell = entry?.first ?: View(this)
            entry?.second?.let { action -> cell.setOnClickListener { action() } }
            line.addView(cell, LinearLayout.LayoutParams(0, if (rowHeight > 0) rowHeight else dp(22f), 1f))
        }
        // A hairline under every line: 114 names in four columns read as a table only when the
        // lines are ruled.
        val wrap = LinearLayout(this)
        wrap.orientation = LinearLayout.VERTICAL
        wrap.addView(line, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))
        val rule = View(this)
        rule.setBackgroundColor((palette.stroke and 0x00FFFFFF) or 0x33000000)
        wrap.addView(rule, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(0.6f).coerceAtLeast(1)))
        return wrap
    }

    private fun sectionHeader(text: String): View = TextView(this).apply {
        this.text = text
        textSize = 12.5f
        setTextColor(palette.gold)
        typeface = Fonts.bold(this@QuranActivity)
        setPadding(dp(18f), dp(16f), dp(18f), dp(6f))
    }

    private fun hintRow(text: String): View = TextView(this).apply {
        this.text = text
        textSize = 12f
        setTextColor(palette.muted)
        Fonts.body(this, this@QuranActivity)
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
            Fonts.body(this, this@QuranActivity)
        })
        column.addView(TextView(this).apply {
            text = body
            textSize = 14.5f
            maxLines = 2
            ellipsize = android.text.TextUtils.TruncateAt.END
            setTextColor(palette.text)
            Fonts.body(this, this@QuranActivity)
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
        private val marks = com.gprayer.app.core.ReadingHistory.marks(this@QuranActivity)
            .sortedWith(compareBy({ it.surah }, { it.ayah }))
        private val notes = com.gprayer.app.core.AyahNotes.all(this@QuranActivity)
        private val sources = com.gprayer.app.core.Sources.groups(this@QuranActivity)
        private val rows: List<View> by lazy { build() }

        private fun build(): List<View> {
            val out = ArrayList<View>()
            out.add(sectionHeader(getString(R.string.index_marks_header)))
            if (marks.isEmpty()) out.add(hintRow(getString(R.string.index_marks_empty)))
            for (mark in marks) {
                val page = com.gprayer.app.core.QuranPages.pageOf(this@QuranActivity, mark.surah, mark.ayah)
                val where = QuranMeta.name(mark.surah) + " · " + com.gprayer.app.core.Digits.of(mark.ayah)
                val labelId = labelRes(mark.label)
                val label = if (labelId != 0) getString(labelId) else getString(R.string.index_mark_plain)
                val row = row(where, label + " · " + getString(R.string.index_mark_meta, com.gprayer.app.core.Digits.of(page)))
                // A coloured bullet, the same colour the mark carries in the reader.
                val bullet = TextView(this@QuranActivity).apply {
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
                    com.gprayer.app.core.ReadingHistory.removeMark(this@QuranActivity, mark.surah, mark.ayah)
                    android.widget.Toast.makeText(this@QuranActivity, R.string.index_mark_removed, android.widget.Toast.LENGTH_SHORT).show()
                    list.adapter = MarksAdapter()
                    true
                }
                out.add(row)
            }

            out.add(sectionHeader(getString(R.string.index_notes_header)))
            if (notes.isEmpty()) out.add(hintRow(getString(R.string.index_notes_empty)))
            for (note in notes) {
                val where = QuranMeta.name(note.surah) + " · " + com.gprayer.app.core.Digits.of(note.ayah)
                val view = noteRow(where, note.text)
                view.setOnClickListener { openAt(note.surah, note.ayah) }
                out.add(view)
            }

            // SPEC: the sources and licences live in Settings → About → Licences, not here.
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

    /**
     * SPEC: the user's decision (19 Dec) - the thirty juz as a three-column, ten-row table.
     */
    /**
     * SPEC: the juz tab carries the three divisions of the mushaf - thirty juz, sixty hizb and
     * two hundred and forty quarters - each under its own header in the same grid, so the screen
     * keeps four tabs and no label has to shrink to fit.
     */
    private inner class JuzAdapter : BaseAdapter() {
        private val columns = 3
        private val juzRows = (QuranMeta.JUZ_COUNT + columns - 1) / columns
        private val hizbRows = (QuranMeta.HIZB_COUNT + columns - 1) / columns
        private val rubRows = (QuranMeta.RUB_COUNT + columns - 1) / columns
        private val headerJuz = juzRows
        private val headerHizb = headerJuz + 1 + hizbRows
        private val count = headerHizb + 1 + rubRows

        override fun getCount(): Int = count
        override fun getItem(position: Int): Any = position
        override fun getItemId(position: Int): Long = position.toLong()

        override fun getView(position: Int, convertView: View?, parent: ViewGroup?): View = when {
            position == headerJuz -> sectionHeader(getString(R.string.quran_tab_juz))
            position < headerJuz -> grid(position, QuranMeta.JUZ_COUNT, 0)
            position == headerHizb -> sectionHeader(getString(R.string.index_hizb))
            position < headerHizb -> grid(position - headerJuz - 1, QuranMeta.HIZB_COUNT, 1)
            else -> grid(position - headerHizb - 1, QuranMeta.RUB_COUNT, 2)
        }

        /** One line of the grid; `kind` picks which division the number belongs to. */
        private fun grid(rowIndex: Int, total: Int, kind: Int): View {
            val cells = ArrayList<Pair<View, (() -> Unit)?>>(columns)
            for (column in 0 until columns) {
                val number = rowIndex * columns + column + 1
                if (number > total) {
                    cells.add(Pair(View(this@QuranActivity), null))
                } else {
                    val (surah, ayah) = when (kind) {
                        0 -> QuranRepository.juzStart(number)
                        1 -> QuranRepository.hizbStart(number)
                        else -> QuranRepository.rubStart(number)
                    }
                    cells.add(Pair(numberedCell(number, QuranMeta.name(surah)), { openAt(surah, ayah) }))
                }
            }
            return gridRow(cells, columns)
        }
    }

    private inner class PageAdapter : BaseAdapter() {
        override fun getCount(): Int = QuranMeta.PAGE_COUNT
        override fun getItem(position: Int): Any = position
        override fun getItemId(position: Int): Long = position.toLong()
        override fun getView(position: Int, convertView: View?, parent: ViewGroup?): View {
            val surah = QuranMeta.pageSurah[position]
            val ayah = QuranMeta.pageAyah[position]
            return row(getString(R.string.page_label, position + 1), QuranMeta.name(surah) + " · " + ayah, 16f)
        }
    }
}
