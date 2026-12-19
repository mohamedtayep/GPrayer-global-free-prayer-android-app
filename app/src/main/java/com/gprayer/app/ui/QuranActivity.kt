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

/** Surah and juz index for the reader. */
class QuranActivity : BaseActivity() {

    private lateinit var palette: Palette
    private lateinit var list: ListView
    private lateinit var tabSurahs: TextView
    private lateinit var tabJuz: TextView
    private var showingJuz = false

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_quran)
        palette = Palette.of(this)
        applyPaletteToStatusBar()
        findViewById<com.gprayer.app.ui.views.BottomTabsView>(R.id.bottomTabs).show(BottomNav.QURAN)

        // SPEC: the Quran tab is a destination of the bottom bar, not a screen you leave.
        findViewById<ImageButton>(R.id.btnBack).visibility = View.GONE
        Fonts.headline(findViewById(R.id.screenTitle), this)
        list = findViewById(R.id.quranList)
        // SPEC: the mushaf index lives in the Quran tab, so this is where it is opened from.
        findViewById<TextView>(R.id.btnIndex).setOnClickListener {
            startActivity(Intent(this@QuranActivity, QuranIndexActivity::class.java))
        }
        findViewById<ImageButton>(R.id.btnSearch).apply {
            setColorFilter(palette.text)
            setOnClickListener { startActivity(Intent(this@QuranActivity, QuranSearchActivity::class.java)) }
        }
        tabSurahs = findViewById(R.id.tabSurahs)
        tabJuz = findViewById(R.id.tabJuz)
        Fonts.body(tabSurahs, this, true)
        Fonts.body(tabJuz, this, true)
        tabSurahs.setOnClickListener { showingJuz = false; updateTabs(); list.adapter = SurahAdapter() }
        tabJuz.setOnClickListener { showingJuz = true; updateTabs(); list.adapter = JuzAdapter() }
        updateTabs()

        list.adapter = SurahAdapter()
        list.setOnItemClickListener { _, _, position, _ ->
            if (showingJuz) {
                val (surah, ayah) = QuranRepository.juzStart(position + 1)
                open(surah, ayah)
            } else {
                open(position + 1, 1)
            }
        }

        findViewById<View>(R.id.btnResume).setOnClickListener {
            val surah = Prefs.quranBookmarkSurah
            if (surah > 0) open(surah, Prefs.quranBookmarkAyah)
        }
        findViewById<View>(R.id.btnResume).visibility =
            if (Prefs.quranBookmarkSurah > 0) View.VISIBLE else View.GONE
        Fonts.body(findViewById(R.id.btnResume), this, true)
        findViewById<View>(R.id.btnLog).apply {
            Fonts.body(this as TextView, this@QuranActivity, true)
            setOnClickListener { startActivity(Intent(this@QuranActivity, ReadingLogActivity::class.java)) }
        }
    }

    private fun updateTabs() {
        tabSurahs.setTextColor(if (showingJuz) palette.muted else palette.gold)
        tabJuz.setTextColor(if (showingJuz) palette.gold else palette.muted)
    }

    private fun open(surah: Int, ayah: Int) {
        startActivity(
            Intent(this, QuranReaderActivity::class.java)
                .putExtra(QuranReaderActivity.EXTRA_SURAH, surah)
                .putExtra(QuranReaderActivity.EXTRA_AYAH, ayah)
        )
    }

    private fun dp(value: Float): Int = (value * resources.displayMetrics.density).toInt()

    /**
     * SPEC: the user's decision (19 Dec) - the Quran tab carries the same table as the index:
     * four surahs to a line, so the whole book is one screen here too and there is only one
     * index in the app. The meccan/medinan line belongs to the surah, not to this list.
     */
    private inner class SurahAdapter : BaseAdapter() {
        private val columns = 4

        override fun getCount(): Int = (QuranMeta.SURAH_COUNT + columns - 1) / columns
        override fun getItem(position: Int): Any = position
        override fun getItemId(position: Int): Long = position.toLong()

        override fun getView(position: Int, convertView: View?, parent: ViewGroup?): View {
            val line = LinearLayout(this@QuranActivity).apply {
                orientation = LinearLayout.HORIZONTAL
                setPadding(dp(6f), 0, dp(6f), 0)
            }
            val rowHeight = dp(20f)
            for (column in 0 until columns) {
                val surah = position * columns + column + 1
                val cell = if (surah > QuranMeta.SURAH_COUNT) {
                    View(this@QuranActivity)
                } else {
                    numberedCell(surah, QuranMeta.name(surah), rowHeight).also {
                        it.setOnClickListener { open(surah, 1) }
                    }
                }
                line.addView(cell, LinearLayout.LayoutParams(0, rowHeight, 1f))
            }
            return line
        }
    }

    /**
     * SPEC: the same cell the index uses - the number in its own ring, the name beside it, one
     * size and one alignment for every row - so the Quran tab and the index read as one table.
     */
    private fun numberedCell(number: Int, name: String, rowHeight: Int): View {
        val cell = LinearLayout(this@QuranActivity)
        cell.orientation = LinearLayout.HORIZONTAL
        cell.gravity = Gravity.CENTER_VERTICAL or Gravity.START
        val ring = (rowHeight - dp(4f)).coerceIn(dp(14f), dp(18f))
        cell.addView(badge(number), LinearLayout.LayoutParams(ring, ring))
        val label = TextView(this@QuranActivity)
        label.text = name
        label.textSize = 11f
        label.maxLines = 1
        label.ellipsize = android.text.TextUtils.TruncateAt.END
        label.setTextColor(palette.text)
        label.gravity = Gravity.CENTER_VERTICAL or Gravity.START
        Fonts.body(label, this@QuranActivity)
        cell.addView(
            label,
            LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, 1f).apply {
                marginStart = dp(4f)
            }
        )
        return cell
    }

    /** The ring: a hairline in the app's gold, the number in the app's digits, dead centre. */
    private fun badge(number: Int): TextView = TextView(this@QuranActivity).apply {
        text = com.gprayer.app.core.Digits.of(number)
        textSize = 11f
        gravity = Gravity.CENTER
        includeFontPadding = false
        setTextColor(palette.gold)
        typeface = Fonts.bold(this@QuranActivity)
        background = android.graphics.drawable.GradientDrawable().apply {
            shape = android.graphics.drawable.GradientDrawable.OVAL
            setColor(0x00000000)
            setStroke(dp(1f).coerceAtLeast(1), (palette.gold and 0x00FFFFFF) or 0x59000000)
        }
    }

    /** SPEC: the juz tab is the same three-column table as the index, ten rows of thirty. */
    private inner class JuzAdapter : BaseAdapter() {
        private val columns = 3

        override fun getCount(): Int = (QuranMeta.JUZ_COUNT + columns - 1) / columns
        override fun getItem(position: Int): Any = position
        override fun getItemId(position: Int): Long = position.toLong()

        override fun getView(position: Int, convertView: View?, parent: ViewGroup?): View {
            val line = LinearLayout(this@QuranActivity).apply {
                orientation = LinearLayout.HORIZONTAL
                setPadding(dp(6f), 0, dp(6f), 0)
            }
            for (column in 0 until columns) {
                val juz = position * columns + column + 1
                val cell = TextView(this@QuranActivity).apply {
                    if (juz <= QuranMeta.JUZ_COUNT) {
                        val (surah, ayah) = QuranRepository.juzStart(juz)
                        text = com.gprayer.app.core.Digits.of(juz) + " " + QuranMeta.name(surah)
                        setOnClickListener { open(surah, ayah) }
                    } else {
                        text = ""
                    }
                    // SPEC: nothing in this app is set under 11sp, the Quran tab included.
                    textSize = 11.5f
                    maxLines = 1
                    gravity = Gravity.CENTER
                    ellipsize = android.text.TextUtils.TruncateAt.END
                    setTextColor(palette.text)
                    Fonts.body(this, this@QuranActivity)
                }
                line.addView(cell, LinearLayout.LayoutParams(0, dp(34f), 1f))
            }
            return line
        }
    }

}
