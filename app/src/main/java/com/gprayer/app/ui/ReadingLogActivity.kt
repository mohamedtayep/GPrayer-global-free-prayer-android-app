package com.gprayer.app.ui

import android.content.Intent
import android.os.Bundle
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.BaseAdapter
import android.widget.FrameLayout
import android.widget.ImageButton
import android.widget.LinearLayout
import android.widget.ListView
import android.widget.TextView
import androidx.appcompat.app.AlertDialog
import com.gprayer.app.R
import com.gprayer.app.core.Fonts
import com.gprayer.app.core.LocaleHelper
import com.gprayer.app.core.Palette
import com.gprayer.app.core.QuranMeta
import com.gprayer.app.core.ReadingHistory
import com.gprayer.app.core.ReadingMark
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter

/** Every place the reader stopped, and the bookmarks the reader set. */
class ReadingLogActivity : BaseActivity(), BottomNav.Tabbed {

    /** الشاشة بتعلن تابها بنفسها؛ البار بيقرأ منها مش بيحسبه */
    override val tab = BottomNav.LIBRARY


    companion object {
        /** Opened from the reader's marks button: the marks alone, with no log tab beside them. */
        const val EXTRA_MARKS_ONLY = "marks_only"

        /** The screen's three sections, in the order the reader uses them. */
        const val SECTION_POSITION = 0
        const val SECTION_MARKS = 1
        const val SECTION_KHATMA = 2
    }

    private lateinit var palette: Palette
    private lateinit var list: ListView
    private lateinit var empty: TextView
    private lateinit var tabLog: TextView
    private lateinit var tabMarks: TextView
    private lateinit var tabKhatma: TextView

    /** The screen's three sections, in the order the reader uses them. */
    private var section = SECTION_POSITION


    private var items: List<ReadingMark> = emptyList()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_reading_log)
        palette = Palette.of(this)
        applyPaletteToStatusBar()
        list = findViewById(R.id.logList)
        empty = findViewById(R.id.emptyText)
        tabLog = findViewById(R.id.tabLog)
        tabMarks = findViewById(R.id.tabMarks)
        tabKhatma = findViewById(R.id.tabKhatma)
        Fonts.body(tabLog, this, true)
        Fonts.body(tabMarks, this, true)
        Fonts.body(tabKhatma, this, true)
        Fonts.body(empty, this)
        findViewById<ImageButton>(R.id.btnBack).apply {
            setColorFilter(palette.text)
            setOnClickListener { finish() }
        }
        Fonts.headline(findViewById(R.id.screenTitle), this)

        tabLog.setOnClickListener { section = SECTION_POSITION; reload() }
        tabMarks.setOnClickListener { section = SECTION_MARKS; reload() }
        tabKhatma.setOnClickListener { section = SECTION_KHATMA; reload() }
        // SPEC: opened for the marks, this screen is the marks - the log tab is not offered.
        if (intent.getBooleanExtra(EXTRA_MARKS_ONLY, false)) {
            section = SECTION_MARKS
            tabLog.visibility = View.GONE
            tabMarks.visibility = View.GONE
            tabKhatma.visibility = View.GONE
            findViewById<TextView>(R.id.screenTitle).setText(R.string.marks_title)
        }
        reload()

        list.setOnItemClickListener { _, _, position, _ ->
            if (section == SECTION_KHATMA) return@setOnItemClickListener
            val mark = items.getOrNull(position) ?: return@setOnItemClickListener
            startActivity(
                Intent(this, MushafReaderActivity::class.java)
                    .putExtra(MushafReaderActivity.EXTRA_SURAH, mark.surah)
                    .putExtra(MushafReaderActivity.EXTRA_AYAH, mark.ayah)
                    .putExtra(
                        MushafReaderActivity.EXTRA_PAGE,
                        if (mark.page > 0) mark.page else com.gprayer.app.core.QuranPages.pageOf(this, mark.surah, mark.ayah)
                    )
            )
        }
        list.setOnItemLongClickListener { _, _, position, _ ->
            val mark = items.getOrNull(position) ?: return@setOnItemLongClickListener false
            if (section != SECTION_MARKS) return@setOnItemLongClickListener false
            AlertDialog.Builder(this)
                .setMessage(R.string.bookmark_remove_confirm)
                .setPositiveButton(R.string.bookmark_remove) { _, _ ->
                    ReadingHistory.removeMark(this, mark.surah, mark.ayah)
                    reload()
                }
                .setNegativeButton(R.string.cancel, null)
                .show()
            true
        }
    }

    override fun onResume() {
        super.onResume()
        reload()
    }

    /**
     * SPEC: one screen, three sections in the order the reader reaches for them - where he
     * stopped, the marks he left, and the khatma he is carrying.
     */
    private fun reload() {
        tabLog.setTextColor(if (section == SECTION_POSITION) palette.gold else palette.muted)
        tabMarks.setTextColor(if (section == SECTION_MARKS) palette.gold else palette.muted)
        tabKhatma.setTextColor(if (section == SECTION_KHATMA) palette.gold else palette.muted)
        items = when (section) {
            SECTION_MARKS -> ReadingHistory.marks(this)
            SECTION_KHATMA -> emptyList()
            else -> lastPosition()
        }
        list.adapter = if (section == SECTION_KHATMA) KhatmaAdapter() else MarkAdapter()
        empty.visibility = if (items.isEmpty() && section != SECTION_KHATMA) View.VISIBLE else View.GONE
        empty.text = when (section) {
            SECTION_MARKS -> getString(R.string.marks_empty)
            SECTION_KHATMA -> ""
            else -> getString(R.string.log_position_empty)
        }
    }

    /** The one place the reader left the mushaf at, or nothing when he has not opened it yet. */
    private fun lastPosition(): List<ReadingMark> {
        val page = com.gprayer.app.core.Prefs.continuePage
        if (page !in 1..com.gprayer.app.core.QuranPages.PAGE_COUNT) return emptyList()
        val surah = com.gprayer.app.core.QuranPages.surahOfPage(this, page)
        val ayah = com.gprayer.app.core.QuranPages.rangeOf(this, page)?.first?.second ?: 1
        return listOf(ReadingMark(surah, ayah, com.gprayer.app.core.Prefs.continueTime, page))
    }

    /** SPEC: the khatma section is the plan, its daily share and what is left, and its own door. */
    private inner class KhatmaAdapter : android.widget.BaseAdapter() {
        override fun getCount(): Int = 1
        override fun getItem(position: Int): Any = position
        override fun getItemId(position: Int): Long = position.toLong()

        override fun getView(position: Int, convertView: View?, parent: android.view.ViewGroup?): View {
            val row = LinearLayout(this@ReadingLogActivity).apply {
                orientation = LinearLayout.VERTICAL
                setPadding(dp(20f), dp(16f), dp(20f), dp(16f))
            }
            val done = com.gprayer.app.core.Prefs.khatmaPagesDone
            val days = com.gprayer.app.core.Prefs.khatmaDays
            row.addView(TextView(this@ReadingLogActivity).apply {
                text = getString(R.string.log_khatma_row)
                textSize = 16f
                setTextColor(palette.text)
                Fonts.body(this, this@ReadingLogActivity, true)
            })
            row.addView(TextView(this@ReadingLogActivity).apply {
                text = getString(R.string.khatma_progress, done) + " · " +
                    getString(R.string.log_khatma_meta, com.gprayer.app.core.Digits.of(days), com.gprayer.app.core.Digits.of(done))
                textSize = 12f
                setTextColor(palette.muted)
                Fonts.body(this, this@ReadingLogActivity)
            })
            row.setOnClickListener {
                startActivity(Intent(this@ReadingLogActivity, KhatmaActivity::class.java))
            }
            return cardOf(row)
        }
    }

    /** SPEC: every row is a card of its own, with air between the cards. */
    private fun cardOf(row: View): View {
        val card = FrameLayout(this)
        card.setPadding(dp(14f), dp(4f), dp(14f), dp(4f))
        row.background = androidx.core.content.ContextCompat.getDrawable(this, R.drawable.card_bg)
        // SPEC: the row opens something, so it carries the small chevron at its end.
        val chevron = android.widget.ImageView(this)
        chevron.setImageResource(R.drawable.ic_chevron_left)
        chevron.setColorFilter(palette.gold)
        val chevronLp = LinearLayout.LayoutParams(dp(14f), dp(14f))
        chevronLp.marginStart = dp(8f)
        (row as? LinearLayout)?.addView(chevron, chevronLp)
        card.addView(
            row,
            FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT)
        )
        return card
    }

    private fun dp(value: Float): Int = (value * resources.displayMetrics.density).toInt()

    private fun timeLabel(millis: Long): String {
        if (millis <= 0L) return ""
        val zone = ZoneId.systemDefault()
        // Arabic month names and Arabic-Indic digits in Arabic, Latin in English.
        val locale = if (com.gprayer.app.core.Prefs.language == "ar") java.util.Locale.forLanguageTag("ar-EG-u-nu-arab")
        else java.util.Locale.ENGLISH
        val formatter = DateTimeFormatter.ofPattern("d MMMM", locale)
        val label = formatter.format(Instant.ofEpochMilli(millis).atZone(zone))
        // CLDR keeps Latin digits for Arabic, so the day is written in Arabic-Indic digits here.
        return if (com.gprayer.app.core.Prefs.language == "ar")
            label.map { if (it in '0'..'9') ('\u0660'.code + (it - '0')).toChar() else it }.joinToString("")
        else label
    }

    private inner class MarkAdapter : BaseAdapter() {
        override fun getCount(): Int = items.size
        override fun getItem(position: Int): Any = items[position]
        override fun getItemId(position: Int): Long = position.toLong()

        override fun getView(position: Int, convertView: View?, parent: ViewGroup?): View {
            val mark = items[position]
            val row = LinearLayout(this@ReadingLogActivity).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                setPadding(dp(18f), dp(13f), dp(18f), dp(13f))
            }
            val texts = LinearLayout(this@ReadingLogActivity).apply { orientation = LinearLayout.VERTICAL }
            texts.addView(TextView(this@ReadingLogActivity).apply {
                val page = if (mark.page > 0) mark.page
                else com.gprayer.app.core.QuranPages.pageOf(this@ReadingLogActivity, mark.surah, mark.ayah)
                text = getString(
                    R.string.mark_row,
                    com.gprayer.app.core.Digits.of(page),
                    QuranMeta.name(mark.surah),
                    com.gprayer.app.core.Digits.of(mark.ayah)
                )
                textSize = 16f
                setTextColor(palette.text)
                Fonts.body(this, this@ReadingLogActivity, true)
            })
            texts.addView(TextView(this@ReadingLogActivity).apply {
                text = timeLabel(mark.time)
                textSize = 11.5f
                setTextColor(palette.muted)
                Fonts.body(this, this@ReadingLogActivity)
            })
            row.addView(texts, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))

            if (section == SECTION_MARKS) {
                row.addView(TextView(this@ReadingLogActivity).apply {
                    text = getString(R.string.bookmark_remove)
                    textSize = 12f
                    setTextColor(palette.gold)
                    setPadding(dp(10f), dp(6f), dp(4f), dp(6f))
                    Fonts.body(this, this@ReadingLogActivity, true)
                    setOnClickListener {
                        ReadingHistory.removeMark(this@ReadingLogActivity, mark.surah, mark.ayah)
                        reload()
                    }
                })
            }
            return cardOf(row)
        }
    }
}
