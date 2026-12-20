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
class ReadingLogActivity : BaseActivity() {

    companion object {
        /** Opened from the reader's marks button: the marks alone, with no log tab beside them. */
        const val EXTRA_MARKS_ONLY = "marks_only"
    }

    private lateinit var palette: Palette
    private lateinit var list: ListView
    private lateinit var empty: TextView
    private lateinit var tabLog: TextView
    private lateinit var tabMarks: TextView
    private var showingMarks = false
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
        Fonts.body(tabLog, this, true)
        Fonts.body(tabMarks, this, true)
        Fonts.body(empty, this)
        findViewById<ImageButton>(R.id.btnBack).apply {
            setColorFilter(palette.text)
            setOnClickListener { finish() }
        }
        Fonts.headline(findViewById(R.id.screenTitle), this)

        tabLog.setOnClickListener { showingMarks = false; reload() }
        tabMarks.setOnClickListener { showingMarks = true; reload() }
        // SPEC: opened for the marks, this screen is the marks - the log tab is not offered.
        if (intent.getBooleanExtra(EXTRA_MARKS_ONLY, false)) {
            showingMarks = true
            tabLog.visibility = View.GONE
            tabMarks.visibility = View.GONE
            findViewById<TextView>(R.id.screenTitle).setText(R.string.marks_title)
        }
        reload()

        list.setOnItemClickListener { _, _, position, _ ->
            val mark = items.getOrNull(position) ?: return@setOnItemClickListener
            startActivity(
                Intent(this, QuranReaderActivity::class.java)
                    .putExtra(QuranReaderActivity.EXTRA_SURAH, mark.surah)
                    .putExtra(QuranReaderActivity.EXTRA_AYAH, mark.ayah)
                    .putExtra(
                        QuranReaderActivity.EXTRA_PAGE,
                        if (mark.page > 0) mark.page else com.gprayer.app.core.QuranPages.pageOf(this, mark.surah, mark.ayah)
                    )
            )
        }
        list.setOnItemLongClickListener { _, _, position, _ ->
            val mark = items.getOrNull(position) ?: return@setOnItemLongClickListener false
            if (!showingMarks) return@setOnItemLongClickListener false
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

    private fun reload() {
        tabLog.setTextColor(if (showingMarks) palette.muted else palette.gold)
        tabMarks.setTextColor(if (showingMarks) palette.gold else palette.muted)
        items = if (showingMarks) ReadingHistory.marks(this) else ReadingHistory.log(this)
        list.adapter = MarkAdapter()
        empty.visibility = if (items.isEmpty()) View.VISIBLE else View.GONE
        empty.text = getString(if (showingMarks) R.string.marks_empty else R.string.log_empty)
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

            if (showingMarks) {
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
            return row
        }
    }
}
