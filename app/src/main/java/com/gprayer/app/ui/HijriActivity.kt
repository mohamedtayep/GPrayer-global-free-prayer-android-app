package com.gprayer.app.ui

import android.app.DatePickerDialog
import android.os.Bundle
import android.text.InputType
import android.view.Gravity
import android.widget.EditText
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
import java.time.LocalDate

/** Converts both ways between the Umm al-Qura Hijri date and the Gregorian one. */
class HijriActivity : BaseActivity(), BottomNav.Tabbed {

    /** الشاشة بتعلن تابها بنفسها؛ البار بيقرأ منها مش بيحسبه */
    override val tab = BottomNav.LIBRARY


    /** This screen draws its own arrow in the header. */
    // بند ٧ (3.0.0): الشاشة بترسم سهمها بنفسها (ic_arrow_back) — العلم ده للشاشات اللي
    // مابترسمش سهم، وإلا الشاشة تطلع بسهمين. الشاشات دي مش محتاجاه.
    override val showsBackArrow: Boolean = false

    private lateinit var palette: Palette
    private lateinit var gregResult: TextView
    private lateinit var hijriResult: TextView
    private lateinit var yearInput: EditText
    private lateinit var monthInput: EditText
    private lateinit var dayInput: EditText
    private var picked: LocalDate = LocalDate.now()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        palette = Palette.of(this)
        applyPaletteToStatusBar()
        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(palette.bg)
        }
        val bar = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(8f), dp(12f), dp(16f), dp(4f))
        }
        bar.addView(ImageButton(this).apply {
            setImageResource(R.drawable.ic_arrow_back)
            contentDescription = getString(R.string.back)
            setBackgroundResource(0)
            setColorFilter(palette.text)
            setPadding(dp(10f), dp(10f), dp(10f), dp(10f))
            setOnClickListener { finish() }
        })
        val title = TextView(this).apply {
            text = getString(R.string.hijri_title)
            setTextColor(palette.gold)
            textSize = 21f
            setPadding(dp(6f), 0, 0, 0)
        }
        Fonts.headline(title, this)
        bar.addView(title)
        root.addView(bar)

        val scroll = ScrollView(this)
        val body = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(18f), dp(8f), dp(18f), dp(28f))
        }
        scroll.addView(body)
        root.addView(scroll, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, 0, 1f))

        body.addView(caption(getString(R.string.hijri_from_gregorian)))
        val pick = TextView(this).apply {
            text = getString(R.string.hijri_pick_date)
            setTextColor(palette.bg)
            background = Ui.rounded(this@HijriActivity, palette.gold)
            gravity = Gravity.CENTER
            textSize = 16f
            setPadding(0, dp(14f), 0, dp(14f))
            setOnClickListener { pickGregorian() }
        }
        Fonts.body(pick, this, isBold = true)
        body.addView(pick)
        gregResult = TextView(this).apply {
            textSize = 18f
            setTextColor(palette.text)
            gravity = Gravity.CENTER
            setPadding(0, dp(14f), 0, dp(18f))
        }
        Fonts.headline(gregResult, this)
        body.addView(gregResult)

        body.addView(caption(getString(R.string.hijri_from_hijri)))
        val row = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        dayInput = numberField(getString(R.string.hijri_day))
        monthInput = numberField(getString(R.string.hijri_month))
        yearInput = numberField(getString(R.string.hijri_year))
        row.addView(dayInput, weight())
        row.addView(monthInput, weight())
        row.addView(yearInput, weight())
        body.addView(row)
        val convert = TextView(this).apply {
            text = getString(R.string.hijri_convert)
            setTextColor(palette.bg)
            background = Ui.rounded(this@HijriActivity, palette.gold)
            gravity = Gravity.CENTER
            textSize = 16f
            setPadding(0, dp(14f), 0, dp(14f))
            setOnClickListener { convertToGregorian() }
        }
        Fonts.body(convert, this, isBold = true)
        body.addView(convert, LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT,
            LinearLayout.LayoutParams.WRAP_CONTENT
        ).apply { topMargin = dp(12f) })
        hijriResult = TextView(this).apply {
            textSize = 18f
            setTextColor(palette.text)
            gravity = Gravity.CENTER
            setPadding(0, dp(14f), 0, 0)
        }
        Fonts.headline(hijriResult, this)
        body.addView(hijriResult)

        setContentView(root)
        showGregorian(LocalDate.now())
    }

    private fun caption(text: String): TextView = TextView(this).apply {
        this.text = text
        setTextColor(palette.muted)
        textSize = 13f
        setPadding(0, dp(10f), 0, dp(8f))
    }.also { Fonts.body(it, this) }

    private fun numberField(hintText: String): EditText = EditText(this).apply {
        inputType = InputType.TYPE_CLASS_NUMBER
        setTextColor(palette.text)
        textSize = 16f
        background = null
        setBackgroundResource(R.drawable.chip_bg)
        setPadding(dp(12f), dp(12f), dp(12f), dp(12f))
        hint = hintText
        setHintTextColor(palette.muted)
        gravity = Gravity.CENTER
    }.also { Fonts.body(it, this) }

    private fun weight(): LinearLayout.LayoutParams =
        LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
            .apply { marginStart = dp(4f); marginEnd = dp(4f) }

    private fun pickGregorian() {
        val now = LocalDate.now()
        DatePickerDialog(
            this,
            { _, year, month, day -> showGregorian(LocalDate.of(year, month + 1, day)) },
            now.year,
            now.monthValue - 1,
            now.dayOfMonth
        ).show()
    }

    private fun showGregorian(date: LocalDate) {
        picked = date
        val (year, month, day) = HijriTable.toHijri(date)
        val months = resources.getStringArray(R.array.hijri_months)
        val monthName = months.getOrElse(month - 1) { "" }
        gregResult.text = getString(R.string.hijri_gregorian_line, Formats.gregorian(this, date)) +
            "\n" + getString(
            R.string.hijri_hijri_line,
            Digits.of(day) + " " + monthName + " " + Digits.of(year)
        )
    }

    private fun convertToGregorian() {
        val day = dayInput.text.toString().toIntOrNull() ?: 0
        val month = monthInput.text.toString().toIntOrNull() ?: 0
        val year = yearInput.text.toString().toIntOrNull() ?: 0
        val date = HijriTable.toGregorian(year, month, day)
        hijriResult.text = if (date == null) {
            getString(R.string.hijri_out_of_range)
        } else {
            getString(R.string.hijri_gregorian_line, Formats.gregorian(this, date))
        }
    }

    private fun dp(value: Float): Int = (value * resources.displayMetrics.density).toInt()
}
