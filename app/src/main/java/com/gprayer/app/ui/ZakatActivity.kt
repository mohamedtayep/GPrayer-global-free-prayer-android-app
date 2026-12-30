package com.gprayer.app.ui

import android.os.Bundle
import android.text.InputType
import android.view.Gravity
import android.view.View
import android.widget.EditText
import android.widget.ImageButton
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import com.gprayer.app.R
import com.gprayer.app.core.Fonts
import com.gprayer.app.core.Palette
import java.text.NumberFormat
import java.util.Locale

/**
 * Zakat on cash and trade goods: the total of what is owned, minus what is owed, is
 * compared with the nisab (85 grams of gold) and 2.5% is due above it. The gold price is
 * typed by the user, so nothing here depends on a rate we would have to keep current.
 */
class ZakatActivity : BaseActivity(), BottomNav.Tabbed {

    /** الشاشة بتعلن تابها بنفسها؛ البار بيقرأ منها مش بيحسبه */
    override val tab = BottomNav.LIBRARY


    /** This screen draws its own arrow in the header. */
    // بند ٧ (3.0.0): الشاشة بترسم سهمها بنفسها (ic_arrow_back) — العلم ده للشاشات اللي
    // مابترسمش سهم، وإلا الشاشة تطلع بسهمين. الشاشات دي مش محتاجاه.
    override val showsBackArrow: Boolean = false

    private lateinit var palette: Palette
    private lateinit var result: TextView
    private lateinit var detail: TextView
    private val fields = LinkedHashMap<String, EditText>()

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
            text = getString(R.string.zakat_title)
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
            setPadding(dp(18f), dp(8f), dp(18f), dp(24f))
        }
        scroll.addView(body)
        root.addView(scroll, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, 0, 1f))

        addField(body, "cash", getString(R.string.zakat_cash))
        addField(body, "gold", getString(R.string.zakat_gold))
        addField(body, "silver", getString(R.string.zakat_silver))
        addField(body, "other", getString(R.string.zakat_other))
        addField(body, "debts", getString(R.string.zakat_debts))
        addField(body, "gram", getString(R.string.zakat_gram_price))

        val button = TextView(this).apply {
            text = getString(R.string.zakat_calc)
            setTextColor(palette.bg)
            background = Ui.rounded(this@ZakatActivity, palette.gold)
            gravity = Gravity.CENTER
            textSize = 16f
            setPadding(0, dp(14f), 0, dp(14f))
            setOnClickListener { calculate() }
        }
        Fonts.body(button, this, isBold = true)
        body.addView(button, LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT,
            LinearLayout.LayoutParams.WRAP_CONTENT
        ).apply { topMargin = dp(18f) })

        result = TextView(this).apply {
            textSize = 22f
            setTextColor(palette.gold)
            setPadding(0, dp(18f), 0, dp(6f))
            gravity = Gravity.CENTER
        }
        Fonts.headline(result, this)
        body.addView(result)

        detail = TextView(this).apply {
            textSize = 13f
            setTextColor(palette.muted)
            gravity = Gravity.CENTER
        }
        Fonts.body(detail, this)
        body.addView(detail)

        setContentView(root)
    }

    private fun addField(parent: LinearLayout, key: String, label: String) {
        val caption = TextView(this).apply {
            text = label
            textSize = 13f
            setTextColor(palette.muted)
            setPadding(0, dp(12f), 0, dp(4f))
        }
        Fonts.body(caption, this)
        parent.addView(caption)
        val input = EditText(this).apply {
            inputType = InputType.TYPE_CLASS_NUMBER or InputType.TYPE_NUMBER_FLAG_DECIMAL
            setTextColor(palette.text)
            textSize = 16f
            setBackgroundResource(R.drawable.chip_bg)
            setPadding(dp(14f), dp(12f), dp(14f), dp(12f))
            hint = "0"
            setHintTextColor(palette.muted)
        }
        Fonts.body(input, this)
        parent.addView(input)
        fields[key] = input
    }

    private fun value(key: String): Double =
        fields[key]?.text?.toString()?.trim()?.replace("٫", ".")?.toDoubleOrNull() ?: 0.0

    private fun calculate() {
        val owned = value("cash") + value("gold") + value("silver") + value("other")
        val debts = value("debts")
        val net = (owned - debts).coerceAtLeast(0.0)
        val gram = value("gram")
        val nisab = 85.0 * gram
        val due = if (gram > 0 && net >= nisab) net * 0.025 else 0.0
        val format = NumberFormat.getNumberInstance(Locale.forLanguageTag(com.gprayer.app.core.LocaleHelper.tag())).apply { maximumFractionDigits = 2 }
        result.text = getString(R.string.zakat_due, format.format(due))
        detail.text = if (gram <= 0) {
            getString(R.string.zakat_need_price)
        } else {
            getString(
                R.string.zakat_detail,
                format.format(net),
                format.format(nisab)
            )
        }
    }

    private fun dp(value: Float): Int = (value * resources.displayMetrics.density).toInt()
}
