package com.gprayer.app.ui

import android.os.Bundle
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.ImageButton
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import com.gprayer.app.R
import com.gprayer.app.core.Digits
import com.gprayer.app.core.Fonts
import com.gprayer.app.core.Formats
import com.gprayer.app.core.HijriTable
import com.gprayer.app.core.Palette
import com.gprayer.app.core.Prayer
import com.gprayer.app.core.TimesRepository
import java.time.LocalDate

/**
 * إمساكية رمضان: a full table for every day of the coming Ramadan - the day of the month, its
 * Gregorian and Hijri dates, and the five prayer times, fajr (when eating stops) through isha.
 * Worked out on the phone from the same prayer times the rest of the app uses, so it needs no
 * network and no table copied from somewhere else.
 */
class ImsakiyyaActivity : BaseActivity() {

    // بند ٧ (3.0.0): الشاشة بترسم سهمها بنفسها (ic_arrow_back) — العلم ده للشاشات اللي
    // مابترسمش سهم، وإلا الشاشة تطلع بسهمين. الشاشات دي مش محتاجاه.
    override val showsBackArrow: Boolean = false

    private lateinit var palette: Palette

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        palette = Palette.of(this)
        applyPaletteToStatusBar()
        setContentView(build())
    }

    private fun dp(value: Float): Int = (value * resources.displayMetrics.density).toInt()

    /** The next Ramadan that starts today or later, and its thirty days. */
    private fun ramadanDays(): List<LocalDate> {
        var date = LocalDate.now(com.gprayer.app.core.Prefs.zone())
        var guard = 0
        while (guard < 400) {
            val (_, month, day) = HijriTable.toHijri(date)
            if (month == 9 && day == 1) break
            date = date.plusDays(1)
            guard++
        }
        val out = ArrayList<LocalDate>()
        var d = date
        while (out.size < 30) {
            val (_, month, _) = HijriTable.toHijri(d)
            if (month != 9) break
            out.add(d)
            d = d.plusDays(1)
        }
        return out
    }

    private fun build(): View {
        val root = LinearLayout(this)
        root.orientation = LinearLayout.VERTICAL
        root.setBackgroundColor(palette.bg)

        val header = LinearLayout(this)
        header.orientation = LinearLayout.HORIZONTAL
        header.gravity = Gravity.CENTER_VERTICAL
        header.setPadding(dp(8f), dp(14f), dp(20f), dp(6f))

        val back = ImageButton(this)
        back.setImageResource(R.drawable.ic_arrow_back)
        back.contentDescription = getString(R.string.back)
        back.background = null
        back.setColorFilter(palette.text)
        back.setPadding(dp(10f), dp(10f), dp(10f), dp(10f))
        back.setOnClickListener { finish() }
        header.addView(back, LinearLayout.LayoutParams(dp(44f), dp(44f)))

        val title = TextView(this)
        title.text = getString(R.string.imsakiyya_title)
        title.setTextColor(palette.gold)
        title.textSize = 24f
        Fonts.headline(title, this)
        header.addView(title, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        root.addView(header)

        val days = ramadanDays()
        val hint = TextView(this)
        hint.text = if (days.isEmpty()) {
            getString(R.string.imsakiyya_none)
        } else {
            getString(R.string.imsakiyya_hint) + " " + getString(R.string.imsakiyya_hijri_year, Digits.of(HijriTable.toHijri(days.first()).first))
        }
        hint.setTextColor(palette.muted)
        hint.textSize = 12f
        Fonts.body(hint, this)
        hint.setPadding(dp(20f), 0, dp(20f), dp(10f))
        root.addView(hint)

        val scroll = ScrollView(this)
        val table = LinearLayout(this)
        table.orientation = LinearLayout.VERTICAL
        table.setPadding(dp(10f), 0, dp(10f), dp(24f))
        table.addView(
            row(
                listOf(
                    getString(R.string.imsakiyya_ramadan_day),
                    getString(R.string.imsakiyya_gregorian),
                    getString(R.string.imsakiyya_hijri),
                    getString(R.string.prayer_fajr),
                    getString(R.string.prayer_dhuhr),
                    getString(R.string.prayer_asr),
                    getString(R.string.prayer_maghrib),
                    getString(R.string.prayer_isha)
                ),
                header = true
            )
        )
        for (day in days) {
            val times = TimesRepository.day(day)
            val (hijriYear, hijriMonth, hijriDay) = HijriTable.toHijri(day)
            table.addView(
                row(
                    listOf(
                        Digits.of(hijriDay),
                        Digits.of(day.dayOfMonth) + "/" + Digits.of(day.monthValue),
                        Digits.of(hijriDay) + "/" + Digits.of(hijriMonth),
                        Formats.time(times.at(Prayer.FAJR), this),
                        Formats.time(times.at(Prayer.DHUHR), this),
                        Formats.time(times.at(Prayer.ASR), this),
                        Formats.time(times.at(Prayer.MAGHRIB), this),
                        Formats.time(times.at(Prayer.ISHA), this)
                    )
                )
            )
        }
        scroll.addView(table)
        root.addView(scroll, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f))
        return root
    }

    /** One table line; every cell keeps the same width so the columns line up down the page. */
    private fun row(cells: List<String>, header: Boolean = false): View {
        val weights = floatArrayOf(0.85f, 1.15f, 1.0f, 1.0f, 1.0f, 1.0f, 1.0f, 1.0f)
        val line = LinearLayout(this)
        line.orientation = LinearLayout.HORIZONTAL
        line.gravity = Gravity.CENTER_VERTICAL
        val bg = android.graphics.drawable.GradientDrawable()
        bg.cornerRadius = dp(10f).toFloat()
        bg.setColor(if (header) palette.card else palette.bg)
        if (!header) bg.setStroke(dp(1f), palette.stroke)
        line.background = bg
        line.setPadding(dp(4f), dp(10f), dp(4f), dp(10f))

        cells.forEachIndexed { index, text ->
            val cell = TextView(this)
            cell.text = text
            cell.gravity = Gravity.CENTER
            cell.textSize = if (header) 10.5f else 12f
            cell.maxLines = 1
            cell.setTextColor(if (header) palette.gold else palette.text)
            Fonts.body(cell, this, isBold = header)
            line.addView(
                cell,
                LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, weights.getOrElse(index) { 1f })
            )
        }

        val wrap = LinearLayout(this)
        wrap.addView(line, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))
        wrap.setPadding(0, 0, 0, dp(6f))
        return wrap
    }
}
