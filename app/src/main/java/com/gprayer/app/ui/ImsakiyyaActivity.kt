package com.gprayer.app.ui

import android.content.Context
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
 * إمساكية رمضان: every day of the coming Ramadan with its fajr (the moment eating stops) and its
 * maghrib (the moment it starts again). Worked out on the phone from the same prayer times the
 * rest of the app uses, so it needs no network and no table copied from somewhere else.
 */
class ImsakiyyaActivity : BaseActivity() {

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
        val today = LocalDate.now(com.gprayer.app.core.Prefs.zone())
        var date = today
        // SPEC: the user's decision (19 Dec) - inside Ramadan the screen shows the month being
        // fasted, not the next one. Walking forward to the 1st skipped the current month entirely.
        if (HijriTable.toHijri(today).second == 9) {
            var back = today
            var steps = 0
            while (steps < 40 && HijriTable.toHijri(back.minusDays(1)).second == 9) {
                back = back.minusDays(1)
                steps++
            }
            date = back
        } else {
            var guard = 0
            while (guard < 400) {
                val (_, month, day) = HijriTable.toHijri(date)
                if (month == 9 && day == 1) break
                date = date.plusDays(1)
                guard++
            }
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
        hint.text = if (days.isEmpty()) getString(R.string.imsakiyya_none) else getString(R.string.imsakiyya_hint)
        hint.setTextColor(palette.muted)
        hint.textSize = 12f
        Fonts.body(hint, this)
        hint.setPadding(dp(20f), 0, dp(20f), dp(10f))
        root.addView(hint)

        // SPEC: the user's decision (19 Dec) - the printed imsakiyya's own columns, worked out on
        // the phone for the reader's place: the day, its Ramadan and Gregorian dates, how long
        // the fast lasts, then the six times from fajr to isha.
        // The ten columns have to fit a 360dp phone, so each one is measured to its widest
        // word: «الأربعاء» needs 40dp, a time with ص/م needs 30dp.
        val columns: List<Pair<Int, Int>> = listOf(
            R.string.imsakiyya_col_day to 38,
            R.string.imsakiyya_col_ramadan to 46,
            R.string.imsakiyya_col_greg to 42,
            R.string.imsakiyya_col_fast to 32,
            Prayer.FAJR.labelRes to 31,
            Prayer.SUNRISE.labelRes to 31,
            Prayer.DHUHR.labelRes to 31,
            Prayer.ASR.labelRes to 31,
            Prayer.MAGHRIB.labelRes to 31,
            Prayer.ISHA.labelRes to 31
        )

        val table = LinearLayout(this)
        table.orientation = LinearLayout.VERTICAL
        table.setPadding(dp(6f), 0, dp(6f), dp(24f))
        table.addView(tableRow(columns.map { getString(it.first) }, columns.map { it.second }, header = true))
        for (day in days) {
            val times = TimesRepository.day(day)
            val (_, _, hijriDay) = HijriTable.toHijri(day)
            val fast = java.time.Duration.between(times.at(Prayer.FAJR), times.at(Prayer.MAGHRIB))
            val weekday = day.dayOfWeek.getDisplayName(
                java.time.format.TextStyle.SHORT,
                com.gprayer.app.core.LocaleHelper.locale(this)
            )
            val monthName = day.month.getDisplayName(
                java.time.format.TextStyle.SHORT,
                com.gprayer.app.core.LocaleHelper.locale(this)
            )
            val gregorian = Digits.of(day.dayOfMonth.toString()) + " " + monthName
            val cells = listOf(
                weekday,
                // One cell carries the whole Ramadan date: the day on its own left the column
                // beside it holding the month, so ten headers did not meet ten cells.
                Digits.of(hijriDay) + " " + getString(R.string.imsakiyya_col_ramadan),
                gregorian,
                fastLabel(fast),
                Formats.time(times.at(Prayer.FAJR), this),
                Formats.time(times.at(Prayer.SUNRISE), this),
                Formats.time(times.at(Prayer.DHUHR), this),
                Formats.time(times.at(Prayer.ASR), this),
                Formats.time(times.at(Prayer.MAGHRIB), this),
                Formats.time(times.at(Prayer.ISHA), this)
            )
            table.addView(tableRow(cells, columns.map { it.second }, header = false))
        }

        // The table is the whole width of the phone; if a narrower screen cannot hold it, it
        // scrolls sideways rather than dropping a column.
        val horizontal = android.widget.HorizontalScrollView(this)
        horizontal.isHorizontalScrollBarEnabled = false
        horizontal.addView(table)
        val scroll = RowFitScroll(this, table)
        scroll.isVerticalScrollBarEnabled = false
        scroll.addView(horizontal)
        root.addView(scroll, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f))
        return root
    }

    /**
     * The month is read a line at a time, so the viewport must end on a row boundary: after every
     * layout the rows are re-cut to the largest height that shows a whole number of them.
     */
    private class RowFitScroll(context: Context, private val table: LinearLayout) : ScrollView(context) {
        private var fitting = false

        // The cut has to land in the same measure pass that draws the frame: resizing the rows in
        // onLayout only took effect on the next one, which is why the first render still showed a
        // half row at the bottom.
        override fun onMeasure(widthSpec: Int, heightSpec: Int) {
            // SPEC: the user's decision (19 Dec) - readable beats "all in one screen": the rows keep
            // their full height and the month scrolls when it no longer fits.
            super.onMeasure(widthSpec, heightSpec)
        }

        /** True when a row's height changed and the table has to be measured again. */
        private fun fitRows(viewport: Int): Boolean {
            if (fitting) return false
            val rows = table.childCount
            if (rows < 3 || viewport <= 0) return false
            // During a measure pass the children have a measured height but no laid-out one.
            val sample = table.getChildAt(1).measuredHeight
            if (sample <= 0) return false
            val fits = viewport / sample
            if (fits < 1 || fits >= rows) return false
            val target = viewport / fits
            if (target == sample) return false
            fitting = true
            for (index in 0 until rows) {
                val row = table.getChildAt(index)
                row.layoutParams = row.layoutParams.also { it.height = target }
            }
            fitting = false
            return true
        }
    }

    /** «١٤:٠٦» - the fast, in hours and minutes, the way the printed table writes it. */
    private fun fastLabel(duration: java.time.Duration): String {
        val minutes = duration.toMinutes().toInt()
        val hours = minutes / 60
        val rest = minutes % 60
        return getString(R.string.imsakiyya_fast_value, Digits.of(hours), Digits.of(rest))
    }

    private fun tableRow(cells: List<String>, widths: List<Int>, header: Boolean): View {
        val line = LinearLayout(this)
        line.orientation = LinearLayout.HORIZONTAL
        line.gravity = Gravity.CENTER_VERTICAL
        line.setPadding(dp(2f), 0, dp(2f), 0)
        val bg = android.graphics.drawable.GradientDrawable()
        bg.cornerRadius = dp(8f).toFloat()
        bg.setColor(if (header) palette.card else palette.bg)
        if (!header) bg.setStroke(dp(1f), palette.stroke)
        line.background = bg
        cells.forEachIndexed { index, text ->
            val cell = TextView(this)
            cell.text = text
            cell.gravity = Gravity.CENTER
            cell.maxLines = 1
            cell.textSize = if (header) 10.5f else 11.5f
            cell.setTextColor(if (header) palette.gold else palette.text)
            Fonts.body(cell, this, isBold = header)
            val cellParams = LinearLayout.LayoutParams(
                dp(widths[index].toFloat()),
                dp(if (header) 32f else 30f)
            )
            // A gap between the columns, so two words never touch.
            cellParams.marginEnd = dp(1f)
            line.addView(cell, cellParams)
        }
        line.layoutParams = LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT,
            ViewGroup.LayoutParams.WRAP_CONTENT
        ).also { it.bottomMargin = dp(1f) }
        return line
    }
}
