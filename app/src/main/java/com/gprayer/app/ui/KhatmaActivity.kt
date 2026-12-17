package com.gprayer.app.ui

import android.os.Bundle
import android.view.Gravity
import android.widget.ImageButton
import android.widget.LinearLayout
import android.widget.TextView
import com.gprayer.app.R
import com.gprayer.app.core.Fonts
import com.gprayer.app.core.Formats
import com.gprayer.app.core.KhatmaScheduler
import com.gprayer.app.core.Palette
import com.gprayer.app.core.Prefs
import java.time.LocalDate

/** A reading plan over the 604 pages of the mushaf, with a daily portion. */
class KhatmaActivity : BaseActivity() {

    private companion object {
        const val PAGES = 604
    }

    private lateinit var palette: Palette
    private lateinit var container: LinearLayout

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_khatma)
        palette = Palette.of(this)
        applyPaletteToStatusBar()
        container = findViewById(R.id.khatmaContainer)
        findViewById<ImageButton>(R.id.btnBack).apply {
            setColorFilter(palette.text)
            setOnClickListener { finish() }
        }
        Fonts.headline(findViewById(R.id.screenTitle), this)
        build()
    }

    private fun dp(value: Float): Int = (value * resources.displayMetrics.density).toInt()

    private fun build() {
        container.removeAllViews()
        val daily = dailyPages()
        val done = Prefs.khatmaPagesDone

        val big = TextView(this)
        big.text = getString(R.string.khatma_progress, done)
        big.textSize = 22f
        big.setTextColor(palette.gold)
        big.typeface = Fonts.display(this)
        big.setPadding(0, dp(12f), 0, dp(4f))
        container.addView(big)

        val bar = android.widget.ProgressBar(this, null, android.R.attr.progressBarStyleHorizontal)
        bar.max = PAGES
        bar.progress = done.coerceIn(0, PAGES)
        bar.layoutParams = LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT,
            dp(10f)
        ).apply { topMargin = dp(8f); bottomMargin = dp(14f) }
        container.addView(bar)

        val dailyText = TextView(this)
        dailyText.text = getString(R.string.khatma_daily, daily)
        dailyText.textSize = 15f
        dailyText.setTextColor(palette.text)
        dailyText.typeface = Fonts.bold(this)
        container.addView(dailyText)

        val behind = behindPages(daily)
        if (behind > 0) {
            val warn = TextView(this)
            warn.text = getString(R.string.khatma_behind, behind)
            warn.textSize = 12.5f
            warn.setTextColor(palette.gold)
            warn.typeface = Fonts.regular(this)
            warn.setPadding(0, dp(6f), 0, 0)
            container.addView(warn)
        }

        val add = TextView(this)
        add.text = getString(R.string.khatma_today_done)
        add.textSize = 15f
        add.gravity = Gravity.CENTER
        add.setTextColor(palette.gold)
        add.typeface = Fonts.bold(this)
        add.setBackgroundResource(R.drawable.chip_bg)
        add.setPadding(0, dp(14f), 0, dp(14f))
        add.layoutParams = LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT,
            LinearLayout.LayoutParams.WRAP_CONTENT
        ).apply { topMargin = dp(18f) }
        add.setOnClickListener {
            Prefs.khatmaPagesDone = (Prefs.khatmaPagesDone + daily).coerceAtMost(PAGES)
            build()
        }
        container.addView(add)

        val daysLabel = TextView(this)
        daysLabel.text = getString(R.string.khatma_days, Prefs.khatmaDays)
        daysLabel.textSize = 13f
        daysLabel.setTextColor(palette.muted)
        daysLabel.typeface = Fonts.regular(this)
        daysLabel.setPadding(0, dp(20f), 0, dp(6f))
        container.addView(daysLabel)

        val row = LinearLayout(this)
        row.orientation = LinearLayout.HORIZONTAL
        for (days in intArrayOf(30, 60, 90)) {
            val chip = TextView(this)
            chip.text = getString(R.string.khatma_days, days)
            chip.textSize = 13f
            chip.gravity = Gravity.CENTER
            chip.typeface = Fonts.bold(this)
            chip.setTextColor(if (Prefs.khatmaDays == days) palette.gold else palette.muted)
            chip.setBackgroundResource(R.drawable.chip_bg)
            val lp = LinearLayout.LayoutParams(0, dp(40f), 1f)
            lp.marginEnd = dp(8f)
            chip.layoutParams = lp
            chip.setOnClickListener {
                Prefs.khatmaDays = days
                build()
            }
            row.addView(chip)
        }
        container.addView(row)

        val restart = TextView(this)
        restart.text = getString(R.string.khatma_start)
        restart.textSize = 14f
        restart.setTextColor(palette.gold)
        restart.typeface = Fonts.bold(this)
        restart.setPadding(0, dp(22f), 0, dp(6f))
        restart.setOnClickListener {
            Prefs.khatmaPagesDone = 0
            Prefs.khatmaStart = LocalDate.now().toEpochDay()
            build()
        }
        container.addView(restart)

        val reminder = TextView(this)
        val hour = Prefs.khatmaReminderHour
        reminder.text = getString(R.string.khatma_reminder) + ": " +
            if (hour < 0) getString(R.string.khatma_reminder_off) else getString(R.string.khatma_reminder_at, Formats.clockHour(this, hour))
        reminder.textSize = 14f
        reminder.setTextColor(palette.text)
        reminder.typeface = Fonts.regular(this)
        reminder.setPadding(0, dp(16f), 0, dp(6f))
        reminder.setOnClickListener { pickReminderHour() }
        container.addView(reminder)

        if (done >= PAGES) {
            val finished = TextView(this)
            finished.text = getString(R.string.khatma_complete)
            finished.textSize = 14f
            finished.setTextColor(palette.gold)
            finished.typeface = Fonts.bold(this)
            finished.setPadding(0, dp(18f), 0, 0)
            container.addView(finished)
        }
    }

    private fun dailyPages(): Int = maxOf(1, (PAGES + Prefs.khatmaDays - 1) / Prefs.khatmaDays)

    private fun behindPages(daily: Int): Int {
        val start = Prefs.khatmaStart
        if (start <= 0L) return 0
        val elapsed = (LocalDate.now().toEpochDay() - start + 1).coerceAtLeast(0)
        val expected = (elapsed * daily).coerceAtMost(PAGES.toLong()).toInt()
        return (expected - Prefs.khatmaPagesDone).coerceAtLeast(0)
    }

    private fun pickReminderHour() {
        val options = listOf(-1, 6, 12, 18, 20, 22)
        val labels = options.map {
            if (it < 0) getString(R.string.khatma_reminder_off) else getString(R.string.khatma_reminder_at, Formats.clockHour(this, it))
        }.toTypedArray()
        val index = options.indexOf(Prefs.khatmaReminderHour).coerceAtLeast(0)
        val dialog = androidx.appcompat.app.AlertDialog.Builder(this)
            .setTitle(R.string.khatma_reminder)
            .setSingleChoiceItems(labels, index) { d, which ->
                Prefs.khatmaReminderHour = options[which]
                KhatmaScheduler.reschedule(this)
                d.dismiss()
                build()
            }
            .setNegativeButton(R.string.cancel, null)
            .create()
        dialog.show()
        val bg = android.graphics.drawable.GradientDrawable()
        bg.cornerRadius = 18 * resources.displayMetrics.density
        bg.setColor(palette.card)
        bg.setStroke(dp(1f), palette.stroke)
        dialog.window?.setBackgroundDrawable(bg)
    }
}
