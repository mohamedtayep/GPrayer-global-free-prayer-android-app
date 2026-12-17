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
import com.gprayer.app.core.QuranDisplay
import com.gprayer.app.core.QuranMeta
import com.gprayer.app.core.TafsirRepository

/**
 * The Muyassar commentary as a book of its own: a surah index, then every verse of the
 * surah with its commentary underneath. Fully offline, and it remembers where you were.
 */
class TafsirBookActivity : BaseActivity() {

    companion object {
        const val EXTRA_SURAH = "tafsir_surah"
    }

    private lateinit var palette: Palette
    private lateinit var list: ListView
    private lateinit var title: TextView
    private lateinit var hint: TextView
    private var surah = 0
    private var textSize = 16f

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        palette = Palette.of(this)
        applyPaletteToStatusBar()
        textSize = Prefs.quranFontSize.takeIf { it > 0f }?.plus(4f) ?: 16f

        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(palette.bg)
        }
        val bar = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(6f), dp(12f), dp(14f), dp(4f))
        }
        bar.addView(ImageButton(this).apply {
            setImageResource(R.drawable.ic_arrow_back)
            setBackgroundResource(0)
            setColorFilter(palette.text)
            setOnClickListener { if (surah != 0) { surah = 0; build() } else finish() }
        }, LinearLayout.LayoutParams(dp(44f), dp(44f)))
        title = TextView(this).apply {
            text = getString(R.string.tafsir_book_title)
            textSize = 19f
            setTextColor(palette.gold)
        }
        Fonts.headline(title, this)
        bar.addView(title, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        bar.addView(TextView(this).apply {
            text = "أ+"
            textSize = 15f
            setTextColor(palette.muted)
            setPadding(dp(10f), dp(8f), dp(10f), dp(8f))
            setOnClickListener { textSize = (textSize + 1f).coerceAtMost(26f); build() }
        })
        bar.addView(TextView(this).apply {
            text = "أ−"
            textSize = 15f
            setTextColor(palette.muted)
            setPadding(dp(10f), dp(8f), dp(10f), dp(8f))
            setOnClickListener { textSize = (textSize - 1f).coerceAtLeast(12f); build() }
        })
        root.addView(bar)

        hint = TextView(this).apply {
            textSize = 11.5f
            setTextColor(palette.muted)
            setPadding(dp(16f), 0, dp(16f), dp(6f))
        }
        Fonts.body(hint, this)
        root.addView(hint)

        list = ListView(this)
        list.divider = null
        list.dividerHeight = 0
        list.setBackgroundColor(palette.bg)
        root.addView(list, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f))
        setContentView(root)

        surah = intent.getIntExtra(EXTRA_SURAH, 0).coerceIn(0, QuranMeta.SURAH_COUNT)
        build()
    }

    private fun build() {
        if (surah == 0) {
            title.text = getString(R.string.tafsir_book_title)
            hint.text = getString(R.string.tafsir_book_hint)
            list.adapter = SurahAdapter()
        } else {
            title.text = getString(R.string.surah_title, QuranMeta.names[surah - 1])
            hint.text = getString(R.string.tafsir_book_hint_surah)
            list.adapter = AyahAdapter()
            list.post { list.setSelection(Prefs.tafsirPosition.takeIf { Prefs.tafsirSurah == surah } ?: 0) }
        }
    }

    private fun dp(v: Float): Int = (v * resources.displayMetrics.density).toInt()

    private inner class SurahAdapter : BaseAdapter() {
        override fun getCount(): Int = QuranMeta.SURAH_COUNT
        override fun getItem(position: Int): Any = position
        override fun getItemId(position: Int): Long = position.toLong()

        override fun getView(position: Int, convertView: View?, parent: ViewGroup?): View {
            val row = LinearLayout(this@TafsirBookActivity).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                setPadding(dp(18f), dp(12f), dp(18f), dp(12f))
            }
            row.addView(TextView(this@TafsirBookActivity).apply {
                text = getString(R.string.surah_title, QuranMeta.names[position])
                textSize = 16f
                setTextColor(palette.text)
                Fonts.body(this, this@TafsirBookActivity)
            }, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
            row.addView(TextView(this@TafsirBookActivity).apply {
                text = getString(R.string.verses_count, QuranMeta.ayahCounts[position])
                textSize = 11.5f
                setTextColor(palette.muted)
            })
            row.setOnClickListener {
                surah = position + 1
                build()
            }
            return row
        }
    }

    private inner class AyahAdapter : BaseAdapter() {
        private val verses: List<String> by lazy { QuranDisplay.surah(this@TafsirBookActivity, surah) }
        override fun getCount(): Int = QuranMeta.ayahCounts[surah - 1]
        override fun getItem(position: Int): Any = position
        override fun getItemId(position: Int): Long = position.toLong()

        override fun getView(position: Int, convertView: View?, parent: ViewGroup?): View {
            val number = position + 1
            val box = LinearLayout(this@TafsirBookActivity).apply {
                orientation = LinearLayout.VERTICAL
                setPadding(dp(18f), dp(12f), dp(18f), dp(14f))
            }
            box.addView(TextView(this@TafsirBookActivity).apply {
                text = getString(R.string.share_card_ayah, QuranMeta.names[surah - 1], number)
                textSize = 11.5f
                setTextColor(palette.gold)
                Fonts.body(this, this@TafsirBookActivity, true)
            })
            val verse = verses.getOrNull(position)
            if (verse != null) {
                box.addView(TextView(this@TafsirBookActivity).apply {
                    text = QuranDisplay.stripBasmala(this@TafsirBookActivity, surah, number, verse)
                    textSize = textSize + 3f
                    setTextColor(palette.gold)
                    typeface = Fonts.script(this@TafsirBookActivity)
                    setLineSpacing(dp(5f).toFloat(), 1.5f)
                    setPadding(0, dp(6f), 0, dp(6f))
                })
            }
            box.addView(TextView(this@TafsirBookActivity).apply {
                text = TafsirRepository.of(this@TafsirBookActivity, surah, number)
                    .ifBlank { getString(R.string.tafsir_missing) }
                textSize = textSize
                setTextColor(palette.text)
                typeface = Fonts.script(this@TafsirBookActivity)
                setLineSpacing(dp(4f).toFloat(), 1.4f)
            })
            return box
        }
    }

    override fun onPause() {
        super.onPause()
        if (surah != 0) {
            Prefs.tafsirSurah = surah
            Prefs.tafsirPosition = list.firstVisiblePosition
        }
    }
}
