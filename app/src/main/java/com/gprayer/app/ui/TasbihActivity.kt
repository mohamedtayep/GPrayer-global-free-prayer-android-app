package com.gprayer.app.ui

import android.os.Build
import android.os.Bundle
import android.os.VibrationEffect
import android.os.Vibrator
import android.view.Gravity
import android.view.ViewGroup
import android.widget.ImageButton
import android.widget.LinearLayout
import android.widget.TextView
import com.gprayer.app.ui.views.TasbihDial
import com.gprayer.app.R
import com.gprayer.app.core.AdhkarCounts
import com.gprayer.app.core.AdhkarRepository
import com.gprayer.app.core.Fonts
import com.gprayer.app.core.Palette
import com.gprayer.app.core.Prefs
import com.gprayer.app.core.TasbihSession

/** A counter that keeps the running total and buzzes on every tap. */
class TasbihActivity : BaseActivity() {

    private lateinit var palette: Palette
    private lateinit var countText: TextView
    private lateinit var totalText: TextView
    private lateinit var hint: TextView
    private lateinit var targetRow: LinearLayout

    /** SPEC: the counter and the remembrances are one screen; this is the chapter being walked. */
    private var session: TasbihSession? = null
    private var dhikrText: TextView? = null
    private var dial: com.gprayer.app.ui.views.TasbihDial? = null
    private var dhikrLabel: TextView? = null
    private var chosenDhikr: String = ""
    private var chosenTarget: Int = 33
    /** The chapter the chosen dhikr came from; its count is stored under that chapter. */
    private var chosenChapter: Int = 0

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_tasbih)
        palette = Palette.of(this)
        applyPaletteToStatusBar()

        findViewById<ImageButton>(R.id.btnBack).apply {
            setColorFilter(palette.text)
            setOnClickListener { finish() }
        }
        Fonts.title(findViewById(R.id.screenTitle), this)
        wireVibrateToggle()

        countText = findViewById(R.id.countText)
        totalText = findViewById(R.id.totalText)
        hint = findViewById(R.id.hintText)
        targetRow = findViewById(R.id.targetRow)
        Fonts.headline(countText, this)
        Fonts.body(totalText, this)
        Fonts.body(hint, this)

        findViewById<android.view.View>(R.id.tapArea).setOnClickListener { addOne() }
        findViewById<TextView>(R.id.resetButton).apply {
            Fonts.body(this, this@TasbihActivity, isBold = true)
            setOnClickListener {
                session?.let { started ->
                    started.reset()
                    AdhkarCounts.clearChapter(this@TasbihActivity, started.chapterId)
                    renderSession(started)
                    return@setOnClickListener
                }
                // SPEC: «تصفير» must clear the number on the dial, which is the chosen dhikr's
                // own count - not only the legacy global counter behind it.
                Prefs.tasbihCount = 0
                if (chosenDhikr.isNotEmpty()) {
                    AdhkarCounts.set(this@TasbihActivity, chosenChapter, chosenDhikr, 0)
                    dial?.count = 0
                }
                render()
            }
        }
        buildTargets()
        buildDial()
        buildDhikrPicker()
        render()
        startSessionIfAsked()
    }

    private fun buildTargets() {
        targetRow.removeAllViews()
        val density = resources.displayMetrics.density
        for (target in intArrayOf(33, 99, 100, 1000, 0)) {
            val chip = TextView(this)
            // SPEC: «بلا نهاية» is the endless counter: a target of zero, no ceiling at all.
            chip.text = if (target == 0) "\u221E" else com.gprayer.app.core.Digits.of(target)
            // SPEC: the ∞ sits small in its face, so the endless chip gets two points more; the
            // numbers beside it stay at the size they had.
            chip.textSize = if (target == 0) 16f else 13.5f
            chip.gravity = Gravity.CENTER
            // SPEC: the ∞ marker needs a face that has it; the interface faces in Urdu, Russian,
            // Turkish and on the royal theme have no U+221E and would draw a box.
            // A chip label is interface text, not scripture: the normal family, bold.
            chip.typeface = Fonts.bold(this)
            chip.setTextColor(if (Prefs.tasbihTarget == target) palette.gold else palette.muted)
            chip.setBackgroundResource(R.drawable.chip_bg)
            val lp = LinearLayout.LayoutParams(0, (40 * density).toInt(), 1f)
            lp.marginEnd = (8 * density).toInt()
            chip.layoutParams = lp
            chip.setOnClickListener {
                Prefs.tasbihTarget = target
                buildTargets()
                render()
            }
            targetRow.addView(chip)
        }
    }

    /**
     * SPEC: the user's decision (19 Dec) - a reminder opens the counter on the remembrance itself:
     * the text on screen, the count the hadith gives, then the next dhikr without leaving.
     */
    private fun startSessionIfAsked() {
        val chapterId = intent.getIntExtra(EXTRA_CHAPTER, 0)
        if (chapterId == 0) return
        val chapter = AdhkarRepository.chapter(this, chapterId) ?: return
        if (chapter.items.isEmpty()) return
        val started = TasbihSession(chapter.id, chapter.items)
        session = started
        targetRow.visibility = android.view.View.GONE

        val text = TextView(this).apply {
            textSize = 16f
            gravity = Gravity.CENTER
            textDirection = android.view.View.TEXT_DIRECTION_RTL
            setTextColor(palette.text)
            Fonts.body(this, this@TasbihActivity)
            setPadding(dp(20f), 0, dp(20f), dp(10f))
        }
        dhikrText = text
        val parent = countText.parent as? ViewGroup
        if (parent != null) {
            parent.addView(text, parent.indexOfChild(countText))
        }
        render()
    }

    private fun renderSession(session: TasbihSession) {
        dhikrText?.text = session.text
        // The dial follows the dhikr the session is on, so the ring fills with its own repeat.
        dial?.target = session.target
        dial?.count = session.done
        dhikrLabel?.text = session.text
        countText.text = com.gprayer.app.core.Digits.of(session.done)
        totalText.text = getString(
            R.string.tasbih_session_position,
            com.gprayer.app.core.Digits.of(session.index + 1),
            com.gprayer.app.core.Digits.of(session.items.size)
        )
        hint.text = when {
            session.finished -> getString(R.string.tasbih_session_done)
            else -> getString(R.string.tasbih_session_repeat, com.gprayer.app.core.Digits.of(session.target))
        }
        hint.setTextColor(if (session.finished) palette.gold else palette.muted)
    }


    /** SPEC: the counter is a dial in the middle of the screen; the whole circle takes the tap. */
    private fun buildDial() {
        val area = findViewById<LinearLayout>(R.id.tapArea)
        findViewById<TextView>(R.id.countText).visibility = android.view.View.GONE
        val size = minOf((resources.displayMetrics.widthPixels * 0.58f).toInt(), dp(300f))
        val view = TasbihDial(this).apply {
            ringColor = palette.gold
            inkColor = palette.text
            mutedColor = palette.muted
            fillColor = palette.card
            onTap = { addOne() }
        }
        dial = view
        area.addView(view, 0, LinearLayout.LayoutParams(size, size).apply {
            gravity = Gravity.CENTER_HORIZONTAL
        })
        area.setOnClickListener { addOne() }
    }

    /** SPEC: the six short remembrances, each with its own count, and a way into every chapter. */
    private fun buildDhikrPicker() {
        // SPEC: the picker goes under the activity's own root. AppCompat wraps the layout in a
        // ContentFrameLayout on some API levels, so a hard cast crashed the screen there.
        val content = findViewById<android.view.ViewGroup>(android.R.id.content)
        val root = (0 until content.childCount)
            .map { content.getChildAt(it) }
            .filterIsInstance<LinearLayout>()
            .firstOrNull()
            ?: LinearLayout(this).also { content.addView(it) }
        val row = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            setPadding(dp(12f), dp(4f), dp(12f), dp(8f))
        }
        val scroller = android.widget.HorizontalScrollView(this).apply {
            isHorizontalScrollBarEnabled = false
            addView(row)
        }
        val label = TextView(this).apply {
            textSize = 16f
            gravity = Gravity.CENTER
            setTextColor(palette.text)
            setPadding(dp(20f), dp(6f), dp(20f), dp(6f))
            Fonts.body(this, this@TasbihActivity)
        }
        dhikrLabel = label
        val labelHolder = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            addView(label)
            addView(scroller)
        }
        root.addView(labelHolder, 1)
        for ((text, count) in SHORT_DHIKR) {
            val chip = TextView(this).apply {
                this.text = text
                textSize = 12.5f
                gravity = Gravity.CENTER
                setPadding(dp(14f), dp(8f), dp(14f), dp(8f))
                setTextColor(palette.text)
                background = android.graphics.drawable.GradientDrawable().apply {
                    cornerRadius = dp(16f).toFloat()
                    setColor(palette.card)
                    setStroke(dp(1f), palette.stroke)
                }
                setOnClickListener {
                    chooseDhikr(text, count)
                }
            }
            row.addView(chip, LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply { marginEnd = dp(8f) })
        }
        val random = TextView(this).apply {
            text = getString(R.string.tasbih_random)
            textSize = 12.5f
            gravity = Gravity.CENTER
            setTextColor(palette.gold)
            setPadding(dp(14f), dp(8f), dp(14f), dp(8f))
            background = android.graphics.drawable.GradientDrawable().apply {
                cornerRadius = dp(16f).toFloat()
                setStroke(dp(1f), palette.gold)
            }
            setOnClickListener {
                val pick = SHORT_DHIKR.random()
                chooseDhikr(pick.first, pick.second)
            }
        }
        row.addView(random, LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.WRAP_CONTENT,
            LinearLayout.LayoutParams.WRAP_CONTENT
        ).apply { marginEnd = dp(8f) })
        val more = TextView(this).apply {
            text = getString(R.string.tasbih_chapters)
            textSize = 12.5f
            gravity = Gravity.CENTER
            setTextColor(palette.gold)
            setPadding(dp(14f), dp(8f), dp(14f), dp(8f))
            setOnClickListener { showChapters() }
        }
        row.addView(more)
        restoreDhikr()
    }

    /**
     * SPEC: the dhikr the reader left the counter on comes back with it. Before this, reopening
     * always dropped to «سبحان الله» whatever was being counted.
     */
    private fun restoreDhikr() {
        val saved = Prefs.tasbihDhikr
        if (saved.isEmpty()) {
            chooseDhikr(SHORT_DHIKR.first().first, SHORT_DHIKR.first().second)
            return
        }
        chosenDhikr = saved
        chosenTarget = Prefs.tasbihDhikrTarget
        chosenChapter = Prefs.tasbihDhikrChapter
        dhikrLabel?.text = saved
        val savedCount = AdhkarCounts.get(this, chosenChapter, saved)
        dial?.count = savedCount
        countText.text = com.gprayer.app.core.Digits.of(savedCount)
        render()
    }

    private fun chooseDhikr(text: String, target: Int, chapter: Int = 0) {
        chosenDhikr = text
        chosenTarget = target
        chosenChapter = chapter
        dhikrLabel?.text = text
        dial?.target = target
        Prefs.tasbihTarget = target
        Prefs.tasbihDhikr = text
        Prefs.tasbihDhikrTarget = target
        Prefs.tasbihDhikrChapter = chapter
        val saved = AdhkarCounts.get(this, chapter, text)
        dial?.count = saved
        countText.text = com.gprayer.app.core.Digits.of(saved)
        render()
    }

    private fun showChapters() {
        val chapters = AdhkarRepository.chapters(this)
        val titles = chapters.map { it.title }.toTypedArray()
        android.app.AlertDialog.Builder(this)
            .setTitle(R.string.tasbih_chapters)
            .setItems(titles) { _, which ->
                val chapter = chapters[which]
                val first = chapter.items.firstOrNull() ?: return@setItems
                chooseDhikr(first.text, first.repeat.coerceAtLeast(1), chapter.id)
            }
            .show()
    }

    private fun addOne() {
        session?.let { started ->
            val moved = started.tap()
            AdhkarCounts.set(this, started.chapterId, started.text, started.done)
            Prefs.recordTasbihTap()
            buzz()
            if (moved && started.finished) AdhkarCounts.clearChapter(this, started.chapterId)
            renderSession(started)
            return
        }
        // A target is a round, not a line to overrun: the tap that fills the round is the one
        // that shows the finished line, and the tap after it starts the next round at one. The
        // lifetime count lives in tasbihTotal, so nothing is lost by wrapping here.
        val target = Prefs.tasbihTarget
        Prefs.tasbihCount = if (target > 0 && Prefs.tasbihCount >= target) 1 else Prefs.tasbihCount + 1
        Prefs.recordTasbihTap()
        if (chosenDhikr.isNotEmpty()) {
            val next = AdhkarCounts.get(this, chosenChapter, chosenDhikr) + 1
            AdhkarCounts.set(this, chosenChapter, chosenDhikr, next)
            dial?.count = next
        }
        buzz()
        render()
    }

    private fun buzz() {
        if (!Prefs.tasbihVibrate) return
        val vibrator = getSystemService(Vibrator::class.java) ?: return
        if (!vibrator.hasVibrator()) return
        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                vibrator.vibrate(VibrationEffect.createOneShot(18, VibrationEffect.DEFAULT_AMPLITUDE))
            } else {
                @Suppress("DEPRECATION")
                vibrator.vibrate(18)
            }
        } catch (e: Exception) {
            // No vibration motor.
        }
    }

    companion object {
        private val SHORT_DHIKR = listOf(
            "سبحان الله" to 33,
            "الحمد لله" to 33,
            "الله أكبر" to 33,
            "لا إله إلا الله" to 100,
            "أستغفر الله" to 100,
            "لا حول ولا قوة إلا بالله" to 100
        )

        /** The chapter to walk, or nothing for the plain counter. */
        const val EXTRA_CHAPTER = "tasbih_chapter"
    }

    /** «اهتزاز»: on by default, remembered, and it silences the buzz on the spot. */
    private fun wireVibrateToggle() {
        val toggle = findViewById<TextView?>(R.id.vibrateToggle) ?: return
        Fonts.body(toggle, this)
        toggle.setOnClickListener {
            Prefs.tasbihVibrate = !Prefs.tasbihVibrate
            paintVibrateToggle(toggle)
            buzz()
        }
        paintVibrateToggle(toggle)
    }

    private fun paintVibrateToggle(toggle: TextView) {
        val on = Prefs.tasbihVibrate
        toggle.setTextColor(if (on) palette.gold else palette.muted)
        toggle.alpha = if (on) 1f else 0.65f
    }

    private fun dp(value: Float): Int = (value * resources.displayMetrics.density).toInt()

    private fun render() {
        val count = Prefs.tasbihCount
        val target = Prefs.tasbihTarget
        countText.text = com.gprayer.app.core.Digits.of(count)
        dial?.target = Prefs.tasbihTarget
        // A stored count from an older build can sit above the target; the dial must not draw a
        // ring fuller than its own circle while it waits for the next tap to wrap it.
        dial?.count = if (target > 0) count.coerceAtMost(target) else count
        totalText.text = getString(R.string.tasbih_total, com.gprayer.app.core.Digits.of(Prefs.tasbihTotal))
        // SPEC: «بلا نهاية» is a target of zero: no «خلصت» line, and no arithmetic on the target.
        val reached = target > 0 && count >= target
        hint.text = when {
            // SPEC: the strings carry a ✓ that no bundled font has, so the mark is taken off the
            // text here rather than left to the phone's own font to draw.
            reached ->
                getString(R.string.tasbih_done).replace("\u2713", "").trim()
            else -> getString(R.string.tasbih_hint)
        }
        hint.setTextColor(if (reached) palette.gold else palette.muted)
    }
}
