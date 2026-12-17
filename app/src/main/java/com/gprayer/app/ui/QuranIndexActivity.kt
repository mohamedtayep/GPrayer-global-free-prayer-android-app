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
import com.gprayer.app.core.QuranMeta
import com.gprayer.app.core.QuranRepository

/** Surahs, juz and pages: the navigation index, available while reading. */
class QuranIndexActivity : BaseActivity() {

    private lateinit var palette: Palette
    private lateinit var list: ListView
    private lateinit var tabSurahs: TextView
    private lateinit var tabJuz: TextView
    private lateinit var tabPages: TextView
    private var mode = 0 // 0 surahs, 1 juz, 2 pages

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_quran_index)
        palette = Palette.of(this)
        applyPaletteToStatusBar()
        list = findViewById(R.id.indexList)
        tabSurahs = findViewById(R.id.tabSurahs)
        tabJuz = findViewById(R.id.tabJuz)
        tabPages = findViewById(R.id.tabPages)
        listOf(tabSurahs, tabJuz, tabPages).forEach { Fonts.body(it, this, true) }
        findViewById<ImageButton>(R.id.btnBack).apply {
            setColorFilter(palette.text)
            setOnClickListener { finish() }
        }
        Fonts.headline(findViewById(R.id.screenTitle), this)
        findViewById<TextView>(R.id.btnDownloadPages).apply {
            Fonts.body(this, this@QuranIndexActivity)
            visibility = if (com.gprayer.app.core.MushafPages.isReady(this@QuranIndexActivity)) View.GONE else View.VISIBLE
            setOnClickListener {
                startActivity(Intent(this@QuranIndexActivity, MushafDownloadActivity::class.java))
            }
        }

        tabSurahs.setOnClickListener { mode = 0; update(); list.adapter = SurahAdapter() }
        tabJuz.setOnClickListener { mode = 1; update(); list.adapter = JuzAdapter() }
        tabPages.setOnClickListener { mode = 2; update(); list.adapter = PageAdapter() }
        update()

        list.adapter = SurahAdapter()
        list.setOnItemClickListener { _, _, position, _ ->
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
            finish()
        }
    }

    private fun update() {
        tabSurahs.setTextColor(if (mode == 0) palette.gold else palette.muted)
        tabJuz.setTextColor(if (mode == 1) palette.gold else palette.muted)
        tabPages.setTextColor(if (mode == 2) palette.gold else palette.muted)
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
            Fonts.body(this, this@QuranIndexActivity)
        })
        return container
    }

    /** The printed index: all 114 surahs in four columns, no scrolling. */
    private inner class SurahAdapter : BaseAdapter() {
        override fun getCount(): Int = (QuranMeta.SURAH_COUNT + 3) / 4
        override fun getItem(position: Int): Any = position
        override fun getItemId(position: Int): Long = position.toLong()

        override fun getView(position: Int, convertView: View?, parent: ViewGroup?): View {
            val row = LinearLayout(this@QuranIndexActivity).apply {
                orientation = LinearLayout.HORIZONTAL
                setPadding(dp(6f), 0, dp(6f), 0)
            }
            for (col in 0 until 4) {
                val surah = position * 4 + col + 1
                val cell = LinearLayout(this@QuranIndexActivity).apply {
                    orientation = LinearLayout.HORIZONTAL
                    gravity = Gravity.CENTER_VERTICAL
                    setPadding(dp(3f), dp(7f), dp(3f), dp(7f))
                }
                if (surah > QuranMeta.SURAH_COUNT) {
                    row.addView(cell, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
                    continue
                }
                val page = com.gprayer.app.core.QuranPages.pageOf(this@QuranIndexActivity, surah, 1)
                cell.addView(TextView(this@QuranIndexActivity).apply {
                    text = QuranMeta.names[surah - 1]
                    textSize = 10.5f
                    maxLines = 1
                    setTextColor(palette.text)
                    Fonts.body(this, this@QuranIndexActivity)
                }, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
                cell.addView(TextView(this@QuranIndexActivity).apply {
                    text = page.toString()
                    textSize = 8.5f
                    setTextColor(palette.muted)
                    Fonts.body(this, this@QuranIndexActivity)
                })
                val index = surah
                cell.setOnClickListener { openSurah(index) }
                row.addView(cell, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
            }
            return row
        }
    }

    private fun openSurah(surah: Int) {
        val page = com.gprayer.app.core.QuranPages.pageOf(this, surah, 1)
        startActivity(
            Intent(this, QuranReaderActivity::class.java)
                .putExtra(QuranReaderActivity.EXTRA_SURAH, surah)
                .putExtra(QuranReaderActivity.EXTRA_AYAH, 1)
                .putExtra(QuranReaderActivity.EXTRA_PAGE, page)
        )
        finish()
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
