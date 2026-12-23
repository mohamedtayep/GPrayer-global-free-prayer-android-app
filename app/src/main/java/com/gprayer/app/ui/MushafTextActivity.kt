package com.gprayer.app.ui

import android.content.Intent
import android.os.Bundle
import android.text.TextUtils
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.BaseAdapter
import android.widget.LinearLayout
import android.widget.ListView
import android.widget.TextView
import com.gprayer.app.R
import com.gprayer.app.core.Digits
import com.gprayer.app.core.Fonts
import com.gprayer.app.core.Palette
import com.gprayer.app.core.Prefs
import com.gprayer.app.core.QuranDisplay
import com.gprayer.app.core.QuranMeta
import com.gprayer.app.core.TranslationRepository

/**
 * «بلغتك» — the reader who does not read Arabic.
 *
 * SPEC (محمد): «لو واحد أجنبي مش عايز عربي، يدخل القارئ بلغته، وفيه زرار يقلبه للمصحف العربي مع
 * خدمة الترجمة». Verse by verse: the Uthmani line with the translation of the reader's own
 * language under it, and a way back to the printed pages.
 */
class MushafTextActivity : BaseActivity() {

    companion object {
        const val EXTRA_SURAH = "surah"
    }

    private lateinit var palette: Palette
    private lateinit var list: ListView
    private lateinit var title: TextView
    private var surah = 1

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        palette = Palette.of(this)
        applyPaletteToStatusBar()
        setContentView(R.layout.activity_mushaf_text)

        list = findViewById(R.id.verseList)
        title = findViewById(R.id.textTitle)
        surah = intent.getIntExtra(EXTRA_SURAH, Prefs.continueSurah).coerceIn(1, QuranMeta.SURAH_COUNT)

        findViewById<View>(R.id.btnMushaf).setOnClickListener {
            startActivity(
                Intent(this, MushafReaderActivity::class.java)
                    .putExtra(MushafReaderActivity.EXTRA_PAGE, Prefs.continuePage.takeIf { it > 0 } ?: 1)
            )
            finish()
        }
        findViewById<View>(R.id.btnPrevSurah).setOnClickListener { go(surah - 1) }
        findViewById<View>(R.id.btnNextSurah).setOnClickListener { go(surah + 1) }

        TranslationRepository.followLanguage(this)
        show()
    }

    private fun go(number: Int) {
        if (number < 1 || number > QuranMeta.SURAH_COUNT) return
        surah = number
        Prefs.continueSurah = surah
        show()
    }

    private fun show() {
        title.text = QuranMeta.name(surah)
        Fonts.body(title, this)
        list.adapter = VerseAdapter(QuranDisplay.surah(this, surah))
        list.setSelection(0)
    }

    /** One verse: its number, the Uthmani line, and the translation under it. */
    private inner class VerseAdapter(private val verses: List<String>) : BaseAdapter() {
        override fun getCount(): Int = verses.size
        override fun getItem(position: Int): Any = verses[position]
        override fun getItemId(position: Int): Long = position.toLong()

        override fun getView(position: Int, convertView: View?, parent: ViewGroup?): View {
            val row = LinearLayout(this@MushafTextActivity).apply {
                orientation = LinearLayout.VERTICAL
                setPadding(dp(16f), dp(12f), dp(16f), dp(14f))
            }
            val number = TextView(this@MushafTextActivity).apply {
                text = Digits.of((position + 1).toString())
                textSize = 12f
                setTextColor(palette.gold)
                gravity = Gravity.CENTER
                background = androidx.core.content.ContextCompat.getDrawable(
                    this@MushafTextActivity, R.drawable.chip_bg
                )
            }
            row.addView(number, LinearLayout.LayoutParams(dp(34f), dp(24f)))

            val arabic = TextView(this@MushafTextActivity).apply {
                text = QuranDisplay.stripBasmala(this@MushafTextActivity, surah, position + 1, verses[position])
                textSize = 21f
                setTextColor(palette.text)
                gravity = Gravity.END or Gravity.CENTER_VERTICAL
                textDirection = View.TEXT_DIRECTION_RTL
                setLineSpacing(dp(8f).toFloat(), 1f)
                typeface = Fonts.mushaf(this@MushafTextActivity)
            }
            val alp = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            )
            alp.topMargin = dp(6f)
            row.addView(arabic, alp)

            val translated = TranslationRepository.ayah(this@MushafTextActivity, surah, position + 1)
            if (translated.isNotEmpty()) {
                val info = TranslationRepository.current(this@MushafTextActivity)
                val rtl = info?.isRtl ?: false
                val line = TextView(this@MushafTextActivity).apply {
                    text = translated
                    textSize = 15f
                    setTextColor(palette.muted)
                    gravity = if (rtl) Gravity.END else Gravity.START
                    textDirection = if (rtl) View.TEXT_DIRECTION_RTL else View.TEXT_DIRECTION_LTR
                    setLineSpacing(dp(4f).toFloat(), 1f)
                    Fonts.body(this, this@MushafTextActivity)
                }
                val lp = LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT
                )
                lp.topMargin = dp(8f)
                row.addView(line, lp)
            }
            return row
        }
    }

    private fun dp(value: Float): Int = (value * resources.displayMetrics.density).toInt()
}
