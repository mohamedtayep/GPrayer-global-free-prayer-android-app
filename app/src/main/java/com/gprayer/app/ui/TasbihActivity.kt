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

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_tasbih)
        palette = Palette.of(this)
        applyPaletteToStatusBar()

        findViewById<ImageButton>(R.id.btnBack).apply {
            setColorFilter(palette.text)
            setOnClickListener { finish() }
        }
        Fonts.headline(findViewById(R.id.screenTitle), this)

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
                Prefs.tasbihCount = 0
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
        for (target in intArrayOf(33, 99, 100)) {
            val chip = TextView(this)
            chip.text = com.gprayer.app.core.Digits.of(target)
            chip.textSize = 14f
            chip.gravity = Gravity.CENTER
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
        val root = findViewById<LinearLayout>(android.R.id.content).getChildAt(0) as LinearLayout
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
        chooseDhikr(SHORT_DHIKR.first().first, SHORT_DHIKR.first().second)
    }

    private fun chooseDhikr(text: String, target: Int) {
        chosenDhikr = text
        chosenTarget = target
        dhikrLabel?.text = text
        dial?.target = target
        Prefs.tasbihTarget = target
        val saved = AdhkarCounts.get(this, 0, text)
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
                chosenDhikr = first.text
                chosenTarget = first.repeat.coerceAtLeast(1)
                dhikrLabel?.text = first.text
                dial?.target = chosenTarget
                dial?.count = AdhkarCounts.get(this, chapter.id, first.text)
                render()
            }
            .show()
    }

    private fun addOne() {
        session?.let { started ->
            val moved = started.tap()
            AdhkarCounts.set(this, started.chapterId, started.text, started.done)
            buzz()
            if (moved && started.finished) AdhkarCounts.clearChapter(this, started.chapterId)
            renderSession(started)
            return
        }
        Prefs.tasbihCount = Prefs.tasbihCount + 1
        Prefs.tasbihTotal = Prefs.tasbihTotal + 1
        if (chosenDhikr.isNotEmpty()) {
            val next = AdhkarCounts.get(this, 0, chosenDhikr) + 1
            AdhkarCounts.set(this, 0, chosenDhikr, next)
            dial?.count = next
        }
        buzz()
        render()
    }

    private fun buzz() {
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

    private fun dp(value: Float): Int = (value * resources.displayMetrics.density).toInt()

    private fun render() {
        val count = Prefs.tasbihCount
        val target = Prefs.tasbihTarget
        countText.text = com.gprayer.app.core.Digits.of(count)
        dial?.target = Prefs.tasbihTarget
        totalText.text = getString(R.string.tasbih_total, com.gprayer.app.core.Digits.of(Prefs.tasbihTotal))
        hint.text = when {
            // SPEC: the strings carry a ✓ that no bundled font has, so the mark is taken off the
            // text here rather than left to the phone's own font to draw.
            target in 1..count && count % target == 0 ->
                getString(R.string.tasbih_done).replace("\u2713", "").trim()
            else -> getString(R.string.tasbih_hint)
        }
        hint.setTextColor(if (target in 1..count && count % target == 0) palette.gold else palette.muted)
    }
}
