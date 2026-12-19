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

    private inner class SurahAdapter : BaseAdapter() {
        override fun getCount(): Int = QuranMeta.SURAH_COUNT
        override fun getItem(position: Int): Any = position
        override fun getItemId(position: Int): Long = position.toLong()

        override fun getView(position: Int, convertView: View?, parent: ViewGroup?): View {
            val row = LinearLayout(this@QuranActivity).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                setPadding(dp(18f), dp(12f), dp(18f), dp(12f))
            }
            val number = TextView(this@QuranActivity).apply {
                text = (position + 1).toString()
                textSize = 12f
                gravity = Gravity.CENTER
                setTextColor(palette.gold)
                Fonts.body(this, this@QuranActivity, true)
            }
            row.addView(number, LinearLayout.LayoutParams(dp(34f), ViewGroup.LayoutParams.WRAP_CONTENT))

            val title = TextView(this@QuranActivity).apply {
                text = getString(R.string.surah_title, QuranMeta.name(position + 1))
                textSize = 18f
                setTextColor(palette.text)
                Fonts.headline(this, this@QuranActivity)
            }
            row.addView(title, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))

            val meta = TextView(this@QuranActivity).apply {
                text = getString(if (QuranMeta.meccan[position]) R.string.meccan else R.string.medinan) + " · " +
                    getString(R.string.verses_count, QuranMeta.ayahCounts[position])
                textSize = 11.5f
                setTextColor(palette.muted)
                Fonts.body(this, this@QuranActivity)
            }
            row.addView(meta)
            return row
        }
    }

    private inner class JuzAdapter : BaseAdapter() {
        override fun getCount(): Int = QuranMeta.JUZ_COUNT
        override fun getItem(position: Int): Any = position
        override fun getItemId(position: Int): Long = position.toLong()

        override fun getView(position: Int, convertView: View?, parent: ViewGroup?): View {
            val (surah, ayah) = QuranRepository.juzStart(position + 1)
            val row = LinearLayout(this@QuranActivity).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                setPadding(dp(18f), dp(14f), dp(18f), dp(14f))
            }
            val title = TextView(this@QuranActivity).apply {
                text = getString(R.string.juz_label, position + 1)
                textSize = 17f
                setTextColor(palette.text)
                Fonts.body(this, this@QuranActivity, true)
            }
            row.addView(title, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
            val meta = TextView(this@QuranActivity).apply {
                text = QuranMeta.name(surah) + " · " + ayah
                textSize = 12f
                setTextColor(palette.muted)
                Fonts.body(this, this@QuranActivity)
            }
            row.addView(meta)
            return row
        }
    }

    private fun toArabicDigits(value: Int): String =
        value.toString().map { if (it in '0'..'9') ('٠'.code + (it - '0')).toChar() else it }.joinToString("")
}
