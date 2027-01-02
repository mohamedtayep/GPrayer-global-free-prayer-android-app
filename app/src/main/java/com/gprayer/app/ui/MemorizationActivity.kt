package com.gprayer.app.ui

import android.content.Intent

import android.os.Bundle
import android.text.SpannableString
import android.text.Spanned
import android.text.method.LinkMovementMethod
import android.text.style.BackgroundColorSpan
import android.text.style.ClickableSpan
import android.text.style.ForegroundColorSpan
import android.text.style.UnderlineSpan
import android.view.Gravity
import android.view.View
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import com.gprayer.app.R
import com.gprayer.app.core.HifzDigits
import com.gprayer.app.core.Fonts
import com.gprayer.app.core.HifzItem
import com.gprayer.app.core.HifzPrefs
import com.gprayer.app.core.HifzReminder
import com.gprayer.app.core.Formats
import com.gprayer.app.core.Palette
import com.gprayer.app.core.QuranMeta
import com.gprayer.app.core.QuranRepository
import com.gprayer.app.core.ReadingPosition
import com.gprayer.app.core.WordHiding
import java.time.DayOfWeek
import java.time.LocalDate

/**
 * The memorisation plan, and the sitting itself.
 *
 * The screen carries the passage, the daily plan and the progress card; "start" turns the
 * same screen into the practice: the ayah with part of it covered, a tap reveals one word,
 * and the next ayah follows. Everything is stored by [HifzPrefs] in the app's own
 * preferences file, so the backup carries the progress with the settings.
 *
 * SPEC: day 3 - word level hiding, self test, offline plan.
 */
class MemorizationActivity : BaseActivity() {

    // بند ٧ (3.0.0): الشاشة دي مش بترسم سهم بنفسها، وكانت من غير أي طريق رجوع على تليفون
    // مافيهوش زرار رجوع. السهم الموحّد بييجي من BaseActivity.
    override val showsBackArrow: Boolean = true

    private lateinit var palette: Palette
    private var recitation: com.gprayer.app.core.RecitationController? = null

    /** «تلقين»: الآية بصوت القارئ، وبعدها سكوت ١.٢٥ ضعف مدتها، وبعدين اللي بعدها. */
    private var talqeenOn = false
    private var talqeenTo = 0
    private val main = android.os.Handler(android.os.Looper.getMainLooper())
    private val talqeenListener = object : com.gprayer.app.core.RecitationController.Listener {
        override fun onState(state: com.gprayer.app.core.RecitationState) {}
        override fun onAyahFinished(surah: Int, ayah: Int) {
            if (!talqeenOn) return
            if (ayah >= talqeenTo) {
                talqeenOn = false
                toast(getString(R.string.hifz_talqeen_done))
                return
            }
            // السكوت قدّ مدة الآية × ١.٢٥ — من توقيتات التلاوة اللي التطبيق شايلها.
            val gap = ((recitation?.durationMs() ?: 0L) * 5L) / 4L
            main.postDelayed({
                if (talqeenOn) runCatching { recitation?.play(surah, ayah + 1, ayah + 1) }
            }, gap.coerceAtLeast(800L))
        }
    }
    private lateinit var container: LinearLayout
    private lateinit var scroll: ScrollView

    /** The sitting, when one is running. */
    private var queue: List<HifzItem> = emptyList()
    private var index = 0
    private val revealed = LinkedHashSet<Int>()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        palette = Palette.of(this)
        applyPaletteToStatusBar()
        scroll = ScrollView(this)
        container = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(20f), dp(8f), dp(20f), dp(28f))
        }
        scroll.addView(container)
        setContentView(scroll)
        // The reminder follows the plan: booked on open, rebuilt whenever the plan changes.
        HifzReminder.schedule(this)
        showPlan()
    }

    // ---- the plan screen --------------------------------------------------

    private fun showPlan() {
        container.removeAllViews()
        val plan = HifzPrefs.plan(this)
        val items = HifzPrefs.items(this).filter { it.surah == plan.surah && it.ayah in plan.from..plan.to }
        val solid = items.count { it.strength >= 4 }
        val due = HifzPrefs.todayQueue(this)

        container.addView(title(getString(R.string.hifz_title), 24f))
        container.addView(caption(getString(R.string.hifz_sub)))

        container.addView(section(getString(R.string.hifz_section_range)))
        container.addView(row(getString(R.string.hifz_surah), QuranMeta.name(plan.surah)) {
            pickSurah(plan)
        })
        container.addView(stepperRow(getString(R.string.hifz_from), plan.from) { delta ->
            val from = (plan.from + delta).coerceIn(1, plan.to)
            HifzPrefs.setPlan(this, plan.surah, from, plan.to)
            showPlan()
        })
        container.addView(stepperRow(getString(R.string.hifz_to), plan.to) { delta ->
            val total = QuranMeta.ayahCounts[plan.surah - 1]
            val to = (plan.to + delta).coerceIn(plan.from, total)
            HifzPrefs.setPlan(this, plan.surah, plan.from, to)
            showPlan()
        })

        container.addView(section(getString(R.string.hifz_section_plan)))
        container.addView(stepperRow(
            getString(R.string.hifz_each_day),
            HifzPrefs.dailyTarget(this).takeIf { it > 0 } ?: plan.ayahCount,
            suffix = ""
        ) { delta ->
            val current = HifzPrefs.dailyTarget(this).takeIf { it > 0 } ?: plan.ayahCount
            HifzPrefs.setDailyTarget(this, (current + delta).coerceIn(1, 40))
            showPlan()
        })
        container.addView(row(getString(R.string.hifz_days), daysLabel()) { pickDays() })

        // The progress card: what is settled, out of what was planned.
        val card = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            background = Ui.rounded(this@MemorizationActivity, palette.card, 12f, palette.stroke)
            setPadding(dp(14f), dp(14f), dp(14f), dp(14f))
        }
        card.layoutParams = LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT,
            LinearLayout.LayoutParams.WRAP_CONTENT
        ).apply { topMargin = dp(18f) }
        val top = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        top.addView(body(getString(R.string.hifz_progress)).apply {
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
        })
        top.addView(TextView(this).apply {
            text = getString(R.string.hifz_progress_value, HifzDigits.of(solid), HifzDigits.of(items.size))
            textSize = 17f
            typeface = Fonts.display(this@MemorizationActivity)
            setTextColor(palette.gold)
        })
        card.addView(top)
        card.addView(bar(if (items.isEmpty()) 0 else solid * 100 / items.size))
        card.addView(caption(
            if (due.isEmpty()) getString(R.string.hifz_due_none)
            else getString(R.string.hifz_due_today, HifzDigits.of(due.size))
        ))
        // The card is the way in to the review: tapping it sits down with what is due.
        card.isClickable = true
        card.setOnClickListener { startSitting(HifzPrefs.todayQueue(this)) }
        container.addView(card)

        container.addView(cta(getString(R.string.hifz_start)) { startSitting(due) })
        container.addView(ghost(getString(R.string.hifz_review_due)) {
            startSitting(HifzPrefs.todayQueue(this))
        })
        container.addView(row(
            getString(R.string.hifz_reminder_row),
            if (HifzPrefs.reminderHour(this) < 0) getString(R.string.khatma_reminder_off)
            else getString(R.string.khatma_reminder_at, HifzDigits.text(Formats.clockHour(this, HifzPrefs.reminderHour(this))))
        ) { pickReminderHour() })

        // قرار محمد (٢ يناير): الشاشة دي بقت «الحفظ» — الخطة والاختبار في مكان واحد، فالزرار
        // اللي بيبدأ الاختبار على نفس المدى بقى الزرار الأساسي (ذهبي) مش زرار ثانوي.
        container.addView(primary(getString(R.string.hifz_self_test)) {
            startActivity(
                Intent(this, HifzTestActivity::class.java)
                    .putExtra(HifzTestActivity.EXTRA_SURAH, plan.surah)
                    .putExtra(HifzTestActivity.EXTRA_FROM, plan.from)
                    .putExtra(HifzTestActivity.EXTRA_TO, plan.to)
            )
        })

        // قرار محمد (٢ يناير): «تلقين» — يسمّعك الآية ويقف قدّ مدتها ونُصّ عشان تردّدها،
        // وبعدين اللي بعدها لحد آخر المدى. قابل للإيقاف في أي لحظة.
        container.addView(
            ghost(getString(if (talqeenOn) R.string.hifz_talqeen_stop else R.string.hifz_talqeen)) {
                toggleTalqeen(plan.from, plan.to, plan.surah)
            }
        )

        val streak = HifzPrefs.streak(this)
        if (streak > 0) container.addView(banner(getString(R.string.hifz_streak, HifzDigits.of(streak)), ok = true))

        if (HifzPrefs.isPlanDay(this)) {
            container.addView(banner(
                getString(
                    R.string.hifz_today_banner,
                    QuranMeta.name(plan.surah) + " " + HifzDigits.of(plan.from) + "–" + HifzDigits.of(plan.to)
                ),
                ok = true
            ))
        } else {
            container.addView(banner(getString(R.string.hifz_today_none), ok = false))
        }
    }

    private fun daysLabel(): String {
        val days = HifzPrefs.planDays(this)
        if (days.size >= 7) return getString(R.string.hifz_days_every)
        if (days.size <= 3) return days.sortedBy { it.value }.joinToString(" · ") { shortDay(it) }
        return getString(R.string.hifz_days_count, HifzDigits.of(days.size))
    }

    private fun shortDay(day: DayOfWeek): String {

        val arabic = arrayOf("الاثنين", "الثلاثاء", "الأربعاء", "الخميس", "الجمعة", "السبت", "الأحد")
        // قرار محمد (٢٨ ديسمبر): أسماء الأيام تتبع لغة الواجهة نفسها، مش عربي/إنجليزي بس —
        // الدالة كانت بتعرض إنجليزي لأي لغة تانية (ألماني، تركي، أوردو…).
        if (com.gprayer.app.core.LocaleHelper.tag() == "ar") return arabic[day.value - 1]
        val symbols = java.text.DateFormatSymbols(com.gprayer.app.core.LocaleHelper.locale(this))
        val index = if (day.value == 7) 1 else day.value + 1
        return symbols.shortWeekdays.getOrNull(index) ?: symbols.weekdays.getOrNull(index) ?: ""
    }

    // ---- the sitting ------------------------------------------------------

    private fun startSitting(items: List<HifzItem>) {
        if (items.isEmpty()) {
            toast(getString(R.string.hifz_due_none))
            return
        }
        queue = items
        index = 0
        revealed.clear()
        showPractice()
    }

    private fun showPractice() {
        container.removeAllViews()
        val item = queue[index]
        val text = QuranRepository.ayah(this, item.surah, item.ayah)
        val words = WordHiding.words(text)
        val hidden = WordHiding.hiddenIndexes(words.size, item.hidePercent)

        container.addView(title(QuranMeta.name(item.surah) + " · " + HifzDigits.of(item.ayah), 22f))
        container.addView(caption(
            getString(R.string.hifz_practice_progress, HifzDigits.of(index + 1), HifzDigits.of(queue.size))
        ))

        val card = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            background = Ui.rounded(this@MemorizationActivity, palette.bg, 12f, palette.stroke)
            setPadding(dp(16f), dp(18f), dp(16f), dp(18f))
        }
        card.layoutParams = LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT,
            LinearLayout.LayoutParams.WRAP_CONTENT
        ).apply { topMargin = dp(14f) }
        card.addView(ayahView(words, hidden))
        container.addView(card)

        container.addView(caption(getString(R.string.hifz_hidden_hint)))
        // قرار محمد (٢ يناير): «اسمع» — بيشغّل الآية بصوت القارئ اللي اختاره المستخدم من
        // التسجيل المنزّل، ويشتغل قبل التغطية وبعد الكشف وبراحته. نفس محرّك التلاوة اللي
        // القارئ بيستخدمه، مفيش مشغّل جديد ولا مسار تنزيل جديد.
        container.addView(ghost(getString(R.string.hifz_listen)) { listen(item) })
        container.addView(cta(getString(R.string.hifz_reveal_all)) {
            revealed.addAll(hidden)
            showPractice()
        })
        container.addView(ghost(getString(R.string.hifz_next_ayah)) {
            HifzPrefs.save(this, item.copy(lastSeen = LocalDate.now().toEpochDay()))
            if (index + 1 < queue.size) {
                index++
                revealed.clear()
                showPractice()
            } else {
                HifzPrefs.touchDay(this)
                toast(getString(R.string.hifz_session_done))
                showPlan()
            }
        })
        container.addView(ghost(getString(R.string.test_back)) { showPlan() })

        // The reader opens on the same ayah, so the sitting can turn into reading.
        container.addView(row(getString(R.string.hifz_open_reader), "") {
            ReadingPosition.set(this, item.surah, item.ayah)
            startActivity(
                Intent(this, MushafReaderActivity::class.java)
                    .putExtra(MushafReaderActivity.EXTRA_SURAH, item.surah)
                    .putExtra(MushafReaderActivity.EXTRA_AYAH, item.ayah)
            )
        })
    }

    /** «تلقين»: ayah by ayah to the end of the range, with a gap to repeat after each one. */
    private fun toggleTalqeen(from: Int, to: Int, surah: Int) {
        if (talqeenOn) {
            talqeenOn = false
            main.removeCallbacksAndMessages(null)
            runCatching { recitation?.stop() }
            showPlan()
            return
        }
        runCatching {
            if (recitation == null) {
                recitation = com.gprayer.app.core.RecitationController.create(this)
                recitation?.addListener(talqeenListener)
            }
            talqeenTo = to
            talqeenOn = true
            recitation?.play(surah, from, from)
        }.onFailure { toast(getString(R.string.hifz_listen_unavailable)) }
        showPlan()
    }

    /** Plays the ayah being memorised from the reciter the reader already chose. */
    private fun listen(item: HifzItem) {
        runCatching {
            if (recitation == null) recitation = com.gprayer.app.core.RecitationController.create(this)
            recitation?.play(item.surah, item.ayah, item.ayah)
        }.onFailure { toast(getString(R.string.hifz_listen_unavailable)) }
    }

    override fun onDestroy() {
        runCatching { recitation?.stop() }
        recitation = null
        super.onDestroy()
    }

    /** The ayah with the covered words tappable: a tap uncovers that one word. */
    private fun ayahView(words: List<String>, hidden: Set<Int>): TextView {
        val view = TextView(this)
        view.textSize = 26f
        view.typeface = Fonts.display(this)
        view.setTextColor(palette.text)
        view.setLineSpacing(dp(10f).toFloat(), 1f)
        view.gravity = Gravity.CENTER
        view.movementMethod = LinkMovementMethod.getInstance()

        val builder = SpannableString(words.joinToString(" "))
        var cursor = 0
        words.forEachIndexed { i, word ->
            val start = cursor
            val end = start + word.length
            if (i in hidden && i !in revealed) {
                builder.setSpan(BackgroundColorSpan(palette.card), start, end, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
                builder.setSpan(ForegroundColorSpan(palette.card), start, end, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
                builder.setSpan(UnderlineSpan(), start, end, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
                builder.setSpan(object : ClickableSpan() {
                    override fun onClick(widget: View) {
                        revealed.add(i)
                        showPractice()
                    }
                }, start, end, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
            }
            cursor = end + 1
        }
        view.text = builder
        return view
    }

    // ---- pickers ----------------------------------------------------------

    private fun pickSurah(plan: HifzPrefs.Plan) {
        val names = (0 until QuranMeta.SURAH_COUNT).map { i -> "${HifzDigits.of(i + 1)} · ${QuranMeta.name(i + 1)}" }.toTypedArray()
        androidx.appcompat.app.AlertDialog.Builder(this)
            .setTitle(R.string.hifz_surah)
            .setItems(names) { _, which ->
                val surah = which + 1
                val total = QuranMeta.ayahCounts[surah - 1]
                HifzPrefs.setPlan(this, surah, 1, minOf(total, plan.ayahCount.coerceAtLeast(5)))
                showPlan()
            }
            .show()
    }

    /** The reminder hour: off, or one of the quiet ones the app already offers. */
    private fun pickReminderHour() {
        val options = listOf(-1, 5, 6, 12, 18, 20, 22)
        val labels = options.map {
            if (it < 0) getString(R.string.khatma_reminder_off)
            else getString(R.string.khatma_reminder_at, HifzDigits.text(Formats.clockHour(this, it)))
        }.toTypedArray()
        val index = options.indexOf(HifzPrefs.reminderHour(this)).coerceAtLeast(0)
        androidx.appcompat.app.AlertDialog.Builder(this)
            .setTitle(R.string.hifz_reminder_row)
            .setSingleChoiceItems(labels, index) { d, which ->
                HifzPrefs.setReminderHour(this, options[which])
                if (options[which] < 0) HifzReminder.cancel(this) else HifzReminder.schedule(this)
                d.dismiss()
                showPlan()
            }
            .setNegativeButton(R.string.test_restart, null)
            .show()
    }

    private fun pickDays() {
        val days = DayOfWeek.values()
        val labels = days.map { shortDay(it) }.toTypedArray()
        val current = HifzPrefs.planDays(this)
        val checked = BooleanArray(days.size) { current.contains(days[it]) }
        androidx.appcompat.app.AlertDialog.Builder(this)
            .setTitle(R.string.hifz_days)
            .setMultiChoiceItems(labels, checked) { _, which, isChecked -> checked[which] = isChecked }
            .setPositiveButton(R.string.rec_apply) { _, _ ->
                HifzPrefs.setPlanDays(this, days.filterIndexed { i, _ -> checked[i] }.toSet())
                showPlan()
            }
            .setNegativeButton(R.string.test_restart, null)
            .show()
    }

    // ---- small building blocks -------------------------------------------

    private fun dp(value: Float): Int = (value * resources.displayMetrics.density).toInt()

    private fun title(text: String, size: Float): TextView = TextView(this).apply {
        this.text = text
        textSize = size
        typeface = Fonts.display(this@MemorizationActivity)
        setTextColor(palette.text)
        setPadding(0, dp(14f), 0, dp(2f))
    }

    private fun caption(text: String): TextView = TextView(this).apply {
        this.text = text
        textSize = 12f
        typeface = Fonts.regular(this@MemorizationActivity)
        setTextColor(palette.muted)
        setPadding(0, 0, 0, dp(4f))
    }

    private fun body(text: String, bold: Boolean = false): TextView = TextView(this).apply {
        this.text = text
        textSize = 15f
        typeface = if (bold) Fonts.bold(this@MemorizationActivity) else Fonts.regular(this@MemorizationActivity)
        setTextColor(palette.text)
    }

    private fun section(text: String): TextView = TextView(this).apply {
        this.text = text
        textSize = 12f
        typeface = Fonts.regular(this@MemorizationActivity)
        setTextColor(palette.gold)
        setPadding(0, dp(18f), 0, dp(4f))
    }

    private fun row(label: String, value: String, onClick: () -> Unit): LinearLayout {
        val row = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            minimumHeight = dp(52f)
            setOnClickListener { onClick() }
        }
        row.addView(body(label).apply {
            setTextColor(palette.muted)
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
        })
        if (value.isNotEmpty()) row.addView(body(value).apply { setTextColor(palette.text) })
        row.addView(hairline())
        return wrap(row)
    }

    private fun stepperRow(label: String, value: Int, suffix: String = "", onChange: (Int) -> Unit): LinearLayout {
        val row = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            minimumHeight = dp(52f)
        }
        row.addView(body(label).apply {
            setTextColor(palette.muted)
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
        })
        val step = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        step.addView(stepButton("\u2212") { onChange(-1) })
        step.addView(TextView(this).apply {
            text = HifzDigits.of(value) + suffix
            textSize = 20f
            typeface = Fonts.display(this@MemorizationActivity)
            setTextColor(palette.text)
            gravity = Gravity.CENTER
            width = dp(56f)
        })
        step.addView(stepButton("+") { onChange(1) })
        row.addView(step)
        row.addView(hairline())
        return wrap(row)
    }

    private fun stepButton(label: String, onClick: () -> Unit): TextView = TextView(this).apply {
        text = label
        textSize = 17f
        gravity = Gravity.CENTER
        setTextColor(palette.gold)
        background = Ui.rounded(this@MemorizationActivity, palette.bg, 8f, palette.stroke)
        layoutParams = LinearLayout.LayoutParams(dp(32f), dp(32f))
        setOnClickListener { onClick() }
    }

    private fun bar(percent: Int): View {
        val track = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            background = Ui.rounded(this@MemorizationActivity, palette.stroke, 2f)
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, dp(4f)
            ).apply { topMargin = dp(12f); bottomMargin = dp(8f) }
        }
        val fill = View(this).apply {
            background = Ui.rounded(this@MemorizationActivity, palette.gold, 2f)
            layoutParams = LinearLayout.LayoutParams(0, dp(4f)).apply {
                weight = percent.coerceIn(0, 100) / 100f
            }
        }
        track.addView(fill)
        return track
    }

    private fun cta(label: String, onClick: () -> Unit): TextView = TextView(this).apply {
        text = label
        textSize = 17f
        gravity = Gravity.CENTER
        typeface = Fonts.bold(this@MemorizationActivity)
        setTextColor(palette.bg)
        background = Ui.rounded(this@MemorizationActivity, palette.gold, 12f)
        layoutParams = LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT, dp(52f)
        ).apply { topMargin = dp(16f) }
        setOnClickListener { onClick() }
    }

    /** The one action the screen exists for: start the test on the plan's own range. */
    private fun primary(label: String, onClick: () -> Unit): TextView = TextView(this).apply {
        text = label
        textSize = 16f
        gravity = Gravity.CENTER
        typeface = Fonts.regular(this@MemorizationActivity)
        setTextColor(palette.bg)
        background = Ui.rounded(this@MemorizationActivity, palette.gold, 12f, palette.gold)
        layoutParams = LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT, dp(48f)
        ).apply { topMargin = dp(10f) }
        setOnClickListener { onClick() }
    }

    private fun ghost(label: String, onClick: () -> Unit): TextView = TextView(this).apply {
        text = label
        textSize = 16f
        gravity = Gravity.CENTER
        typeface = Fonts.regular(this@MemorizationActivity)
        setTextColor(palette.text)
        background = Ui.rounded(this@MemorizationActivity, palette.bg, 12f, palette.stroke)
        layoutParams = LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT, dp(48f)
        ).apply { topMargin = dp(10f) }
        setOnClickListener { onClick() }
    }

    private fun banner(text: String, ok: Boolean): LinearLayout {
        val row = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            background = Ui.rounded(this@MemorizationActivity, palette.bg, 12f, palette.stroke)
            setPadding(dp(12f), dp(10f), dp(12f), dp(10f))
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply { topMargin = dp(14f) }
        }
        row.addView(View(this).apply {
            background = Ui.rounded(this@MemorizationActivity, if (ok) palette.accent else palette.gold, 4f)
            layoutParams = LinearLayout.LayoutParams(dp(8f), dp(8f)).apply { marginEnd = dp(8f) }
        })
        row.addView(TextView(this).apply {
            this.text = text
            textSize = 12f
            typeface = Fonts.regular(this@MemorizationActivity)
            setTextColor(palette.text)
        })
        return row
    }

    private fun hairline(): View = View(this).apply {
        setBackgroundColor(palette.divider)
        layoutParams = LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT, dp(1f)
        )
    }

    /** Wraps a row so its hairline sits under the whole row, not beside it. */
    private fun wrap(row: LinearLayout): LinearLayout {
        val outer = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        row.removeView(row.getChildAt(row.childCount - 1))
        outer.addView(row)
        outer.addView(hairline())
        return outer
    }

    private fun toast(text: String) {
        android.widget.Toast.makeText(this, text, android.widget.Toast.LENGTH_SHORT).show()
    }
}
