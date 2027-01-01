package com.gprayer.app.ui

import android.content.Intent
import android.os.Bundle
import android.view.Gravity
import android.widget.ImageButton
import android.widget.LinearLayout
import android.widget.TextView
import com.gprayer.app.R
import com.gprayer.app.core.DayTimes
import com.gprayer.app.core.Digits
import com.gprayer.app.core.Fonts
import com.gprayer.app.core.Formats
import com.gprayer.app.core.Palette
import com.gprayer.app.core.Prayer
import com.gprayer.app.core.Prefs
import com.gprayer.app.core.TimesRepository
import java.time.LocalDate
import java.time.YearMonth

/** The whole stored year is browsable: every day of the month with its five times. */
class MonthActivity : BaseActivity(), BottomNav.Tabbed {

    /** الشاشة بتعلن تابها بنفسها؛ البار بيقرأ منها مش بيحسبه */
    override val tab = BottomNav.LIBRARY


    private lateinit var palette: Palette
    private lateinit var container: LinearLayout
    private lateinit var headerRow: LinearLayout
    private lateinit var title: TextView
    private lateinit var yearLabel: TextView
    private var month: YearMonth = YearMonth.now()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_month)
        palette = Palette.of(this)
        applyPaletteToStatusBar()

        container = findViewById(R.id.monthContainer)
        headerRow = findViewById(R.id.monthHeaderRow)
        title = findViewById(R.id.monthTitle)
        yearLabel = findViewById(R.id.monthYear)
        Fonts.headline(title, this)
        Fonts.body(yearLabel, this)

        findViewById<ImageButton>(R.id.btnBack).apply {
            setColorFilter(palette.text)
            setOnClickListener { finish() }
        }
        findViewById<ImageButton>(R.id.btnPrev).apply {
            setColorFilter(palette.text)
            setOnClickListener { month = month.minusMonths(1); render() }
        }
        findViewById<ImageButton>(R.id.btnNext).apply {
            setColorFilter(palette.text)
            setOnClickListener { month = month.plusMonths(1); render() }
        }
        findViewById<ImageButton>(R.id.btnShare).apply {
            setColorFilter(palette.text)
            setOnClickListener { shareMonth() }
        }
        buildHeader()
        render()
    }

    private fun dp(value: Float): Int = (value * resources.displayMetrics.density).toInt()

    /** The whole month as plain text: readable in WhatsApp, notes or a message. */
    private fun shareMonth() {
        // بند ١٨ (مراجعة ١ يناير): النص بيحسب مواقيت الشهر كله (TimesRepository.year) —
        // كان على المين ثريد. بقى في ثريد خلفي، والقائمة بتتفتح على المين ثريد بعده.
        val atMonth = month
        Thread {
            val text = runCatching { monthShareText(atMonth) }.getOrNull() ?: return@Thread
            runOnUiThread { openShare(text) }
        }.apply { name = "month-share"; isDaemon = true }.start()
    }

    private fun monthShareText(atMonth: java.time.YearMonth): String {
        val builder = StringBuilder()
        builder.append(Prefs.city.ifBlank { getString(R.string.city_unknown) })
            .append(" — ")
            .append(Formats.monthTitle(this, atMonth))
            .append('\n')
        builder.append(getString(R.string.today_times)).append('\n')
        val yearDays = runCatching { TimesRepository.year(this, atMonth.year) }.getOrDefault(emptyList())
        for (day in 1..atMonth.lengthOfMonth()) {
            val date = atMonth.atDay(day)
            val times = yearDays.firstOrNull { it.date == date } ?: continue
            builder.append(Formats.gregorian(this, date))
            for (prayer in Prayer.all) {
                builder.append("  ")
                    .append(getString(prayer.labelRes))
                    .append(' ')
                    .append(Formats.time(times.at(prayer), this))
            }
            builder.append('\n')
        }
        return builder.toString()
    }

    private fun openShare(text: String) {
        val intent = Intent(Intent.ACTION_SEND).apply {
            type = "text/plain"
            putExtra(Intent.EXTRA_SUBJECT, Formats.monthTitle(this@MonthActivity, month))
            putExtra(Intent.EXTRA_TEXT, text)
        }
        startActivity(Intent.createChooser(intent, getString(R.string.share_via)))
    }

    private fun buildHeader() {
        headerRow.removeAllViews()
        val labels = listOf(getString(R.string.col_day)) + Prayer.five.map { getString(it.labelRes) }
        for ((index, label) in labels.withIndex()) {
            val tv = TextView(this)
            tv.text = label
            tv.textSize = 11f
            tv.gravity = if (index == 0) Gravity.START else Gravity.CENTER
            tv.setTextColor(palette.muted)
            Fonts.body(tv, this, true)
            headerRow.addView(tv, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, if (index == 0) 0.9f else 1f))
        }
    }

    private fun render() {
        val months = resources.getStringArray(R.array.gregorian_months)
        title.text = months[month.monthValue - 1]
        yearLabel.text = Digits.of(String.format(java.util.Locale.US, "%d", month.year))
        container.removeAllViews()

        // بند ٣٠: حساب السنة كلها (٣٦٦ يوم) كان على المين ثريد، فالشاشة تتجمّد أول ما تفتح.
        // بقى على ثريد، والصفوف بتتبني على المين ثريد لما الحساب يخلص.
        val wanted = month
        kotlin.concurrent.thread {
            val yearDays = runCatching { TimesRepository.year(this, wanted.year) }
                .getOrDefault(emptyList())
            runOnUiThread {
                if (month != wanted || isFinishing) return@runOnUiThread
                container.removeAllViews()
                val today = LocalDate.now(Prefs.zone())
                for (day in 1..wanted.lengthOfMonth()) {
                    val date = wanted.atDay(day)
                    val dayTimes = yearDays.firstOrNull { it.date == date } ?: continue
                    container.addView(buildRow(date, dayTimes, date == today))
                }
            }
        }
    }

    private fun buildRow(date: LocalDate, times: DayTimes, isToday: Boolean): LinearLayout {
        val row = LinearLayout(this)
        row.orientation = LinearLayout.HORIZONTAL
        row.setPadding(dp(8f), dp(9f), dp(8f), dp(9f))
        if (isToday) row.setBackgroundResource(R.drawable.row_current_bg)

        val dayLabel = TextView(this)
        // أرقام عربية-هندية زي باقي الجدول: العمود كان لاتيني لوحده (بند ٣٧)
        val dayText = com.gprayer.app.core.Digits.of(date.dayOfMonth)
        dayLabel.text = if (isToday) {
            "$dayText | ${Formats.hijriDay(date, Prefs.hijriOffset)}"
        } else {
            dayText
        }
        dayLabel.textSize = 12.5f
        dayLabel.setTextColor(if (isToday) palette.gold else palette.text)
        Fonts.body(dayLabel, this, isBold = isToday)
        row.addView(dayLabel, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 0.9f))

        for (prayer in Prayer.five) {
            val tv = TextView(this)
            tv.text = Formats.timeCompact(times.at(prayer), this)
            tv.textSize = 12f
            tv.gravity = Gravity.CENTER
            tv.setTextColor(if (isToday) palette.text else palette.muted)
            Fonts.body(tv, this)
            row.addView(tv, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
        }
        return row
    }
}
