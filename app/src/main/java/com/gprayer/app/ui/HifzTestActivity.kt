package com.gprayer.app.ui

import android.os.Bundle
import android.view.Gravity
import android.view.View
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import com.gprayer.app.R
import com.gprayer.app.core.Fonts
import com.gprayer.app.core.HifzDigits
import com.gprayer.app.core.HifzDraw
import com.gprayer.app.core.HifzGrade
import com.gprayer.app.core.HifzItem
import com.gprayer.app.core.HifzPrefs
import com.gprayer.app.core.HifzScheduler
import com.gprayer.app.core.Palette
import com.gprayer.app.core.QuranMeta
import com.gprayer.app.core.QuranRepository
import com.gprayer.app.core.WordHiding
import java.time.LocalDate

/**
 * The self test: the ayah with part of it covered, then "reveal", then the memoriser rates
 * himself. The rating is what sets the next review - good 7 days, fair 3, weak tomorrow -
 * so the test does the scheduling instead of a separate settings screen.
 *
 * Two ways to sit the test, and the random one is the default: ayahs drawn from the whole
 * mushaf, not only the passage being worked on, so an ayah learned months ago can turn up
 * and show whether it is still there. The other mode walks the current passage in order.
 *
 * SPEC: day 3 - self test that feeds the spaced repetition, questions drawn at random.
 */
class HifzTestActivity : BaseActivity() {

    // بند ٧ (3.0.0): الشاشة دي مش بترسم سهم بنفسها، وكانت من غير أي طريق رجوع على تليفون
    // مافيهوش زرار رجوع. السهم الموحّد بييجي من BaseActivity.
    override val showsBackArrow: Boolean = true

    companion object {
        const val EXTRA_SURAH = "surah"
        const val EXTRA_FROM = "from"
        const val EXTRA_TO = "to"
        const val EXTRA_MODE = "mode"
        const val MODE_RANDOM = "random"
        const val MODE_PASSAGE = "passage"

        /** How many ayahs one sitting holds. */
        private const val SESSION = 5

        /** The grade colours are the ones the design fixes for this screen. */
        private const val GOOD = 0xFF6FBF8B.toInt()
        private const val MID = 0xFFE3A857.toInt()
        private const val BAD = 0xFFE2738C.toInt()
    }

    private lateinit var palette: Palette
    private lateinit var container: LinearLayout

    private var surah = 1
    private var from = 1
    private var to = 1
    private var position = 0
    private var revealed = false
    private var reviewed = 0

    private var random = true
    private var session: List<HifzDraw.Spot> = emptyList()
    private val answered = LinkedHashSet<String>()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        palette = Palette.of(this)
        applyPaletteToStatusBar()
        surah = intent.getIntExtra(EXTRA_SURAH, 1).coerceIn(1, QuranMeta.SURAH_COUNT)
        val total = QuranMeta.ayahCounts[surah - 1]
        from = intent.getIntExtra(EXTRA_FROM, 1).coerceIn(1, total)
        to = intent.getIntExtra(EXTRA_TO, from).coerceIn(from, total)
        random = intent.getStringExtra(EXTRA_MODE) != MODE_PASSAGE
        if (random) newSession()

        val scroll = ScrollView(this)
        container = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(20f), dp(8f), dp(20f), dp(28f))
        }
        scroll.addView(container)
        setContentView(scroll)
        build()
    }

    /** A fresh draw from the whole mushaf, skipping what this sitting already asked. */
    private fun newSession() {
        session = HifzDraw.spreadSession(java.util.Random(System.nanoTime()), SESSION, answered)
        position = 0
        revealed = false
    }

    private fun spot(): Pair<Int, Int> =
        if (random && session.isNotEmpty()) {
            val draw = session[position.coerceIn(0, session.size - 1)]
            draw.surah to draw.ayah
        } else {
            surah to (from + position).coerceIn(from, to)
        }

    private val count: Int get() = if (random && session.isNotEmpty()) session.size else to - from + 1

    private fun build() {
        container.removeAllViews()
        val (spotSurah, spotAyah) = spot()
        val item = HifzPrefs.item(this, spotSurah, spotAyah) ?: HifzItem(spotSurah, spotAyah)
        val text = QuranRepository.ayah(this, spotSurah, spotAyah)
        val words = WordHiding.words(text)
        val hidden = WordHiding.hiddenIndexes(words.size, maxOf(40, item.hidePercent))

        container.addView(title(headerText()))
        container.addView(caption(
            getString(R.string.test_sub, HifzDigits.of(position + 1), HifzDigits.of(count))
        ))
        container.addView(modes())
        container.addView(dots())

        val card = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            background = Ui.rounded(this@HifzTestActivity, palette.bg, 12f, palette.stroke)
            setPadding(dp(16f), dp(18f), dp(16f), dp(18f))
        }
        card.layoutParams = LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT,
            LinearLayout.LayoutParams.WRAP_CONTENT
        ).apply { topMargin = dp(12f) }
        card.addView(TextView(this).apply {
            this.text = if (revealed) words.joinToString(" ") else WordHiding.render(words, hidden)
            textSize = 26f
            typeface = Fonts.display(this@HifzTestActivity)
            setTextColor(if (revealed) palette.gold else palette.text)
            gravity = Gravity.CENTER
            setLineSpacing(dp(10f).toFloat(), 1f)
        })
        container.addView(card)

        if (random) {
            container.addView(caption(
                QuranMeta.name(spotSurah) + " · " + HifzDigits.of(spotAyah)
            ))
        }

        val actions = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply { topMargin = dp(14f) }
        }
        actions.addView(action(getString(R.string.test_reveal), solid = true) {
            revealed = true
            build()
        })
        actions.addView(action(getString(R.string.test_restart), solid = false) {
            if (random) newSession() else {
                position = 0
                revealed = false
            }
            build()
        })
        container.addView(actions)

        container.addView(section(getString(R.string.test_grade_title)))
        val grades = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        grades.addView(grade(getString(R.string.test_grade_good), GOOD) { grade(HifzGrade.GOOD) })
        grades.addView(grade(getString(R.string.test_grade_mid), MID) { grade(HifzGrade.HARD) })
        grades.addView(grade(getString(R.string.test_grade_bad), BAD) { grade(HifzGrade.AGAIN) })
        container.addView(grades)

        container.addView(banner(getString(R.string.test_grade_hint), palette.accent))
    }

    private fun headerText(): String =
        if (random) getString(R.string.test_title_random)
        else getString(
            R.string.test_title,
            QuranMeta.name(surah) + " " + HifzDigits.of(from) + "\u2013" + HifzDigits.of(to)
        )

    /** The two ways to sit the test, one tap apart. */
    private fun modes(): LinearLayout {
        val row = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply { topMargin = dp(14f) }
        }
        row.addView(modeChip(getString(R.string.test_mode_random), random) {
            random = true
            answered.clear()
            newSession()
            build()
        })
        row.addView(modeChip(getString(R.string.test_mode_passage), !random) {
            random = false
            position = 0
            revealed = false
            build()
        })
        return row
    }

    /** One dot per ayah in the sitting: done, current, still to come. */
    private fun dots(): LinearLayout {
        val row = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            // Dots follow the reading direction: the first ayah sits on the right.
            layoutDirection = View.LAYOUT_DIRECTION_RTL
            gravity = Gravity.CENTER
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply { topMargin = dp(16f); bottomMargin = dp(4f) }
        }
        for (i in 0 until count) {
            val done = i < position
            val current = i == position
            row.addView(View(this).apply {
                background = Ui.rounded(
                    this@HifzTestActivity,
                    if (current) palette.gold else if (done) palette.accent else palette.stroke,
                    4f
                )
                layoutParams = LinearLayout.LayoutParams(
                    if (current) dp(22f) else dp(8f), dp(8f)
                ).apply { marginEnd = dp(8f) }
            })
        }
        return row
    }

    private fun grade(value: HifzGrade) {
        val today = LocalDate.now().toEpochDay()
        val (spotSurah, spotAyah) = spot()
        val item = HifzPrefs.item(this, spotSurah, spotAyah) ?: HifzItem(spotSurah, spotAyah)
        val next = HifzScheduler.review(item, value, today)
        HifzPrefs.save(this, next)
        HifzPrefs.touchDay(this, today)
        reviewed++
        answered.add("$spotSurah:$spotAyah")

        val days = (next.dueDay - today).coerceAtLeast(1)
        val whenText = if (days <= 1) getString(R.string.test_tomorrow)
        else getString(R.string.test_in_days, HifzDigits.of(days.toInt()))
        toast(getString(R.string.test_due_after, whenText))

        if (position + 1 < count) {
            position++
            revealed = false
            build()
        } else {
            showFinished()
        }
    }

    private fun showFinished() {
        container.removeAllViews()
        container.addView(title(getString(R.string.hifz_title)))
        container.addView(caption(getString(R.string.test_finished, HifzDigits.of(reviewed))))
        val streak = HifzPrefs.streak(this)
        if (streak > 0) container.addView(banner(getString(R.string.hifz_streak, HifzDigits.of(streak)), palette.accent))
        container.addView(ghost(getString(R.string.test_again)) {
            reviewed = 0
            if (random) {
                answered.clear()
                newSession()
            } else {
                position = 0
                revealed = false
            }
            build()
        })
        container.addView(ghost(getString(R.string.test_back)) { finish() })
    }

    // ---- building blocks --------------------------------------------------

    private fun dp(value: Float): Int = (value * resources.displayMetrics.density).toInt()

    private fun title(text: String): TextView = TextView(this).apply {
        this.text = text
        textSize = 22f
        typeface = Fonts.display(this@HifzTestActivity)
        setTextColor(palette.text)
        setPadding(0, dp(14f), 0, dp(2f))
    }

    private fun caption(text: String): TextView = TextView(this).apply {
        this.text = text
        textSize = 12f
        typeface = Fonts.regular(this@HifzTestActivity)
        setTextColor(palette.muted)
    }

    private fun section(text: String): TextView = TextView(this).apply {
        this.text = text
        textSize = 12f
        typeface = Fonts.regular(this@HifzTestActivity)
        setTextColor(palette.gold)
        setPadding(0, dp(20f), 0, dp(6f))
    }

    private fun modeChip(label: String, active: Boolean, onClick: () -> Unit): TextView = TextView(this).apply {
        text = label
        textSize = 13f
        gravity = Gravity.CENTER
        typeface = Fonts.regular(this@HifzTestActivity)
        setTextColor(if (active) palette.gold else palette.muted)
        background = Ui.rounded(
            this@HifzTestActivity, palette.bg, 999f,
            if (active) palette.gold else palette.stroke
        )
        setPadding(dp(14f), dp(7f), dp(14f), dp(7f))
        layoutParams = LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT
        ).apply { marginEnd = dp(8f) }
        setOnClickListener { onClick() }
    }

    private fun action(label: String, solid: Boolean, onClick: () -> Unit): TextView = TextView(this).apply {
        text = label
        textSize = 15f
        gravity = Gravity.CENTER
        typeface = Fonts.regular(this@HifzTestActivity)
        setTextColor(if (solid) palette.gold else palette.text)
        background = Ui.rounded(
            this@HifzTestActivity, palette.bg, 10f,
            if (solid) palette.gold else palette.stroke
        )
        layoutParams = LinearLayout.LayoutParams(0, dp(46f), 1f).apply { marginEnd = dp(10f) }
        setOnClickListener { onClick() }
    }

    private fun grade(label: String, color: Int, onClick: () -> Unit): TextView = TextView(this).apply {
        text = label
        textSize = 15f
        gravity = Gravity.CENTER
        typeface = Fonts.regular(this@HifzTestActivity)
        setTextColor(color)
        background = Ui.rounded(this@HifzTestActivity, palette.bg, 10f, color)
        layoutParams = LinearLayout.LayoutParams(0, dp(46f), 1f).apply { marginEnd = dp(10f) }
        setOnClickListener { onClick() }
    }

    private fun ghost(label: String, onClick: () -> Unit): TextView = TextView(this).apply {
        text = label
        textSize = 16f
        gravity = Gravity.CENTER
        typeface = Fonts.regular(this@HifzTestActivity)
        setTextColor(palette.text)
        background = Ui.rounded(this@HifzTestActivity, palette.bg, 12f, palette.stroke)
        layoutParams = LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT, dp(48f)
        ).apply { topMargin = dp(10f) }
        setOnClickListener { onClick() }
    }

    private fun banner(text: String, dot: Int): LinearLayout {
        val row = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            background = Ui.rounded(this@HifzTestActivity, palette.bg, 12f, palette.stroke)
            setPadding(dp(12f), dp(10f), dp(12f), dp(10f))
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply { topMargin = dp(14f) }
        }
        row.addView(View(this).apply {
            background = Ui.rounded(this@HifzTestActivity, dot, 4f)
            layoutParams = LinearLayout.LayoutParams(dp(8f), dp(8f)).apply { marginEnd = dp(8f) }
        })
        row.addView(TextView(this).apply {
            this.text = text
            textSize = 12f
            typeface = Fonts.regular(this@HifzTestActivity)
            setTextColor(palette.text)
        })
        return row
    }

    private fun toast(text: String) {
        android.widget.Toast.makeText(this, text, android.widget.Toast.LENGTH_SHORT).show()
    }
}
