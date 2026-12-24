package com.gprayer.app.ui

import android.os.Bundle
import android.widget.ImageButton
import android.widget.LinearLayout
import android.widget.TextView
import com.gprayer.app.R
import com.gprayer.app.core.Fonts
import com.gprayer.app.core.Palette
import com.gprayer.app.core.SunnahContent
import com.gprayer.app.core.SunnahItem

/** Nawafil and occasion prayers, each with its narration cited underneath. */
class SunnahActivity : BaseActivity(), BottomNav.Tabbed {

    /** الشاشة بتعلن تابها بنفسها؛ البار بيقرأ منها مش بيحسبه */
    override val tab = BottomNav.LIBRARY


    private lateinit var palette: Palette
    private lateinit var container: LinearLayout

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_sunnah)
        palette = Palette.of(this)
        applyPaletteToStatusBar()
        container = findViewById(R.id.sunnahContainer)
        findViewById<ImageButton>(R.id.btnBack).apply {
            setColorFilter(palette.text)
            setOnClickListener { finish() }
        }
        Fonts.headline(findViewById(R.id.screenTitle), this)

        section(R.string.sunnah_nawafil)
        SunnahContent.nawafil.forEach { card(it) }
        section(R.string.sunnah_occasions)
        SunnahContent.occasions.forEach { card(it) }
        note(SunnahContent.DISCLAIMER)
    }

    private fun dp(value: Float): Int = (value * resources.displayMetrics.density).toInt()

    private fun section(titleRes: Int) {
        val tv = TextView(this).apply {
            text = getString(titleRes)
            textSize = 13f
            letterSpacing = 0.08f
            setTextColor(palette.gold)
            Fonts.body(this, this@SunnahActivity, isBold = true)
        }
        val lp = LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT)
        lp.topMargin = dp(22f)
        lp.bottomMargin = dp(6f)
        container.addView(tv, lp)
    }

    private fun card(item: SunnahItem) {
        val card = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            background = getDrawable(R.drawable.card_bg)
            setPadding(dp(16f), dp(14f), dp(16f), dp(14f))
        }
        val lp = LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT)
        lp.topMargin = dp(8f)
        container.addView(card, lp)

        card.addView(TextView(this).apply {
            text = item.title
            textSize = 18f
            setTextColor(palette.text)
            Fonts.headline(this, this@SunnahActivity)
        })

        card.addView(line(getString(R.string.sunnah_rakats, item.rakats), palette.text, 13.5f, top = 8))
        card.addView(line(getString(R.string.sunnah_time, item.time), palette.muted, 12.5f, top = 4))
        if (item.note.isNotBlank()) {
            card.addView(line(item.note, palette.muted, 12.5f, top = 4))
        }
        card.addView(line(item.source, palette.gold, 11.5f, top = 10))
    }

    private fun line(text: String, color: Int, size: Float, top: Int): TextView {
        val tv = TextView(this).apply {
            this.text = text
            textSize = size
            setTextColor(color)
            setLineSpacing(dp(3f).toFloat(), 1f)
            Fonts.body(this, this@SunnahActivity)
        }
        val lp = LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT)
        lp.topMargin = dp(top.toFloat())
        tv.layoutParams = lp
        return tv
    }

    private fun note(text: String) {
        val tv = TextView(this).apply {
            this.text = text
            textSize = 12f
            setTextColor(palette.muted)
            setLineSpacing(dp(3f).toFloat(), 1f)
            Fonts.body(this, this@SunnahActivity)
        }
        val lp = LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT)
        lp.topMargin = dp(20f)
        container.addView(tv, lp)
    }
}
