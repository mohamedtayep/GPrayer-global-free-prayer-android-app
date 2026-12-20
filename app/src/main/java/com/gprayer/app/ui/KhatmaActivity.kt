package com.gprayer.app.ui

import android.content.Intent
import android.os.Bundle
import android.view.Gravity
import android.view.View
import android.widget.ImageButton
import android.view.ViewGroup
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import com.gprayer.app.R
import com.gprayer.app.core.Fonts
import com.gprayer.app.core.Formats
import com.gprayer.app.core.HifzDigits
import com.gprayer.app.core.KhatmaScheduler
import com.gprayer.app.core.Palette
import com.gprayer.app.core.Prefs
import com.gprayer.app.core.QuranMeta
import com.gprayer.app.core.ReadingPosition
import java.time.LocalDate

/**
 * The khatma: a duration or an end date, a daily portion worked out from what is left, a
 * status line that says whether the reader is ahead or behind, and the last position in
 * the mushaf so the portion starts where the reading stopped.
 *
 * SPEC: day 3 - khatma as a system, automatic redistribution, last position.
 */
class KhatmaActivity : BaseActivity() {

    private lateinit var palette: Palette
    private lateinit var container: LinearLayout

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        palette = Palette.of(this)
        applyPaletteToStatusBar()
        val scroll = ScrollView(this)
        container = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(20f), dp(8f), dp(20f), dp(28f))
        }
        scroll.addView(container)
        setContentView(scroll)
        build()
    }

    private fun build() {
        container.removeAllViews()
        val today = LocalDate.now().toEpochDay()
        val plan = KhatmaScheduler.plan(this, today)
        val portion = KhatmaScheduler.dailyAyahs(this, today)
        val done = plan.done
        val percent = KhatmaScheduler.progressPercent(this)

        // SPEC: every screen except home, the library cards, first run and the reader carries a
        // back control at its top. The khatma screen is not one of the exceptions.
        container.addView(topBar(getString(R.string.khatma_title)))

        // How the plan is set: a number of days, or the day it should end.
        val modes = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply { topMargin = dp(16f) }
        }
        modes.addView(modeChip(getString(R.string.khatma_mode_days), plan.mode == KhatmaScheduler.Mode.DAYS) {
            pickDays()
        })
        modes.addView(modeChip(getString(R.string.khatma_mode_date), plan.mode == KhatmaScheduler.Mode.DATE) {
            pickEndDate()
        })
        container.addView(modes)

        container.addView(row(
            getString(R.string.khatma_mode_days),
            resources.getQuantityString(R.plurals.khatma_days_value, plan.days, HifzDigits.of(plan.days))
        ) { pickDays() })
        container.addView(row(getString(R.string.khatma_mode_date), getString(R.string.khatma_end_date, dateText(LocalDate.ofEpochDay(plan.end)))) { pickEndDate() })
        val daysLeft = KhatmaScheduler.daysLeft(this, today)
        container.addView(row(
            getString(R.string.khatma_remaining_label),
            resources.getQuantityString(R.plurals.khatma_days_value, daysLeft, HifzDigits.of(daysLeft))
        ) {})
        container.addView(row(
            getString(R.string.khatma_daily_label),
            getString(R.string.hifz_ayahs_count, HifzDigits.of(portion))
        ) {})

        val card = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            background = Ui.rounded(this@KhatmaActivity, palette.card, 12f, palette.stroke)
            setPadding(dp(14f), dp(14f), dp(14f), dp(14f))
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply { topMargin = dp(18f) }
        }
        val top = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        top.addView(body(getString(R.string.hifz_progress)).apply {
            setTextColor(palette.muted)
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
        })
        top.addView(TextView(this).apply {
            text = getString(
                R.string.khatma_progress_value,
                HifzDigits.of(done),
                HifzDigits.of(KhatmaScheduler.TOTAL)
            )
            textSize = 17f
            typeface = Fonts.display(this@KhatmaActivity)
            setTextColor(palette.gold)
        })
        card.addView(top)
        card.addView(bar(percent))
        card.addView(caption(getString(R.string.khatma_percent, HifzDigits.of(percent))))
        container.addView(card)

        val (status, amount) = KhatmaScheduler.status(this, today)
        when (status) {
            KhatmaScheduler.Status.BEHIND -> container.addView(banner(
                getString(R.string.khatma_status_behind, HifzDigits.of(amount)), palette.gold
            ))
            KhatmaScheduler.Status.AHEAD -> container.addView(banner(
                getString(R.string.khatma_status_ahead, HifzDigits.of(amount)), palette.accent
            ))
            KhatmaScheduler.Status.ON_TRACK -> container.addView(banner(
                getString(R.string.khatma_status_on_track), palette.accent
            ))
        }

        if (done < KhatmaScheduler.TOTAL) {
            container.addView(cta(getString(R.string.khatma_read_today)) {
                KhatmaScheduler.markRead(this)
                build()
            })
        } else {
            container.addView(banner(getString(R.string.khatma_complete), palette.accent))
        }

        container.addView(ghost(getString(R.string.khatma_redistribute)) {
            val daily = KhatmaScheduler.redistribute(this)
            toast(getString(
                R.string.khatma_redistributed,
                HifzDigits.of(KhatmaScheduler.daysLeft(this)),
                HifzDigits.of(daily)
            ))
            build()
        })

        // Where the reading actually stopped, so the portion starts there.
        val spot = ReadingPosition.get(this)
        if (spot != null) {
            val name = QuranMeta.name(spot.surah)
            container.addView(ghost(getString(
                R.string.khatma_resume_from,
                name + " · " + HifzDigits.of(spot.ayah)
            )) {
                startActivity(
                    Intent(this, QuranReaderActivity::class.java)
                        .putExtra(QuranReaderActivity.EXTRA_SURAH, spot.surah)
                        .putExtra(QuranReaderActivity.EXTRA_AYAH, spot.ayah)
                )
            })
        } else {
            container.addView(caption(getString(R.string.khatma_no_position)))
        }

        container.addView(row(
            getString(R.string.khatma_reminder),
            if (Prefs.khatmaReminderHour < 0) getString(R.string.khatma_reminder_off)
            else getString(R.string.khatma_reminder_at, HifzDigits.text(Formats.clockHour(this, Prefs.khatmaReminderHour)))
        ) { pickReminderHour() })

        container.addView(ghost(getString(R.string.khatma_restart)) {
            KhatmaScheduler.restart(this)
            build()
        })
    }

    // ---- pickers ----------------------------------------------------------

    private fun pickDays() {
        val options = intArrayOf(7, 15, 30, 60, 90, 180, 365)
        val labels = options.map {
            resources.getQuantityString(R.plurals.khatma_days_value, it, HifzDigits.of(it))
        }.toTypedArray()
        androidx.appcompat.app.AlertDialog.Builder(this)
            .setTitle(R.string.khatma_mode_days)
            .setItems(labels) { _, which ->
                KhatmaScheduler.setDuration(this, options[which])
                build()
            }
            .show()
    }

    private fun pickEndDate() {
        val today = LocalDate.now()
        val options = intArrayOf(7, 15, 30, 60, 90, 180, 365)
        val labels = options.map {
            getString(R.string.khatma_end_date, dateText(today.plusDays(it.toLong())))
        }.toTypedArray()
        androidx.appcompat.app.AlertDialog.Builder(this)
            .setTitle(R.string.khatma_mode_date)
            .setItems(labels) { _, which ->
                KhatmaScheduler.setEndDate(this, today.plusDays(options[which].toLong()))
                build()
            }
            .show()
    }

    /** A date in the reader language, with the digits the rest of the screen uses. */
    private fun dateText(date: LocalDate): String {
        val arabic = resources.configuration.locales[0].language.startsWith("ar")
        val locale = if (arabic) java.util.Locale.forLanguageTag("ar-EG") else java.util.Locale.UK
        val text = java.time.format.DateTimeFormatter.ofPattern("d MMMM yyyy", locale).format(date)
        return HifzDigits.text(text)
    }

    private fun pickReminderHour() {
        val options = listOf(-1, 6, 12, 18, 20, 22)
        val labels = options.map {
            if (it < 0) getString(R.string.khatma_reminder_off)
            else getString(R.string.khatma_reminder_at, HifzDigits.text(Formats.clockHour(this, it)))
        }.toTypedArray()
        val index = options.indexOf(Prefs.khatmaReminderHour).coerceAtLeast(0)
        androidx.appcompat.app.AlertDialog.Builder(this)
            .setTitle(R.string.khatma_reminder)
            .setSingleChoiceItems(labels, index) { d, which ->
                Prefs.khatmaReminderHour = options[which]
                KhatmaScheduler.reschedule(this)
                d.dismiss()
                build()
            }
            .setNegativeButton(R.string.test_restart, null)
            .show()
    }

    // ---- building blocks --------------------------------------------------

    private fun dp(value: Float): Int = (value * resources.displayMetrics.density).toInt()

    /** The title with its back arrow on one line: what a finger looks for at the top. */
    private fun topBar(text: String): View {
        val bar = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        val back = ImageButton(this).apply {
            setImageResource(R.drawable.ic_arrow_back)
            contentDescription = getString(R.string.back)
            background = null
            setColorFilter(palette.text)
            setPadding(dp(10f), dp(10f), dp(10f), dp(10f))
            setOnClickListener { finish() }
        }
        bar.addView(back, LinearLayout.LayoutParams(dp(44f), dp(44f)))
        bar.addView(title(text), LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        return bar
    }

    private fun title(text: String): TextView = TextView(this).apply {
        this.text = text
        textSize = 24f
        typeface = Fonts.display(this@KhatmaActivity)
        setTextColor(palette.text)
        setPadding(0, dp(4f), 0, dp(2f))
    }

    private fun caption(text: String): TextView = TextView(this).apply {
        this.text = text
        textSize = 12f
        typeface = Fonts.regular(this@KhatmaActivity)
        setTextColor(palette.muted)
    }

    private fun body(text: String): TextView = TextView(this).apply {
        this.text = text
        textSize = 15f
        typeface = Fonts.regular(this@KhatmaActivity)
        setTextColor(palette.text)
    }

    private fun modeChip(label: String, active: Boolean, onClick: () -> Unit): TextView = TextView(this).apply {
        text = label
        textSize = 14f
        gravity = Gravity.CENTER
        typeface = Fonts.bold(this@KhatmaActivity)
        setTextColor(if (active) palette.gold else palette.muted)
        background = Ui.rounded(this@KhatmaActivity, palette.bg, 999f, if (active) palette.gold else palette.stroke)
        setPadding(dp(16f), dp(8f), dp(16f), dp(8f))
        layoutParams = LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT
        ).apply { marginEnd = dp(8f) }
        setOnClickListener { onClick() }
    }

    private fun row(label: String, value: String, onClick: () -> Unit): LinearLayout {
        val outer = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        val inner = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            minimumHeight = dp(52f)
            setOnClickListener { onClick() }
        }
        inner.addView(body(label).apply {
            setTextColor(palette.muted)
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
        })
        if (value.isNotEmpty()) inner.addView(body(value).apply { setTextColor(palette.text) })
        outer.addView(inner)
        outer.addView(View(this).apply {
            setBackgroundColor(palette.divider)
            layoutParams = LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, dp(1f))
        })
        return outer
    }

    private fun bar(percent: Int): View {
        val track = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            background = Ui.rounded(this@KhatmaActivity, palette.stroke, 2f)
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, dp(4f)
            ).apply { topMargin = dp(12f); bottomMargin = dp(8f) }
        }
        track.addView(View(this).apply {
            background = Ui.rounded(this@KhatmaActivity, palette.gold, 2f)
            layoutParams = LinearLayout.LayoutParams(0, dp(4f)).apply {
                weight = percent.coerceIn(0, 100) / 100f
            }
        })
        return track
    }

    private fun cta(label: String, onClick: () -> Unit): TextView = TextView(this).apply {
        text = label
        textSize = 17f
        gravity = Gravity.CENTER
        typeface = Fonts.bold(this@KhatmaActivity)
        setTextColor(palette.bg)
        background = Ui.rounded(this@KhatmaActivity, palette.gold, 12f)
        layoutParams = LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT, dp(52f)
        ).apply { topMargin = dp(16f) }
        setOnClickListener { onClick() }
    }

    private fun ghost(label: String, onClick: () -> Unit): TextView = TextView(this).apply {
        text = label
        textSize = 16f
        gravity = Gravity.CENTER
        typeface = Fonts.regular(this@KhatmaActivity)
        setTextColor(palette.text)
        background = Ui.rounded(this@KhatmaActivity, palette.bg, 12f, palette.stroke)
        layoutParams = LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT, dp(48f)
        ).apply { topMargin = dp(10f) }
        setOnClickListener { onClick() }
    }

    private fun banner(text: String, dot: Int): LinearLayout {
        val row = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            background = Ui.rounded(this@KhatmaActivity, palette.bg, 12f, palette.stroke)
            setPadding(dp(12f), dp(10f), dp(12f), dp(10f))
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply { topMargin = dp(14f) }
        }
        row.addView(View(this).apply {
            background = Ui.rounded(this@KhatmaActivity, dot, 4f)
            layoutParams = LinearLayout.LayoutParams(dp(8f), dp(8f)).apply { marginEnd = dp(8f) }
        })
        row.addView(TextView(this).apply {
            this.text = text
            textSize = 12f
            typeface = Fonts.regular(this@KhatmaActivity)
            setTextColor(palette.text)
        })
        return row
    }

    private fun toast(text: String) {
        android.widget.Toast.makeText(this, text, android.widget.Toast.LENGTH_SHORT).show()
    }
}
