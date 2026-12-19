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
        /** The chapter to walk, or nothing for the plain counter. */
        const val EXTRA_CHAPTER = "tasbih_chapter"
    }

    private fun dp(value: Float): Int = (value * resources.displayMetrics.density).toInt()

    private fun render() {
        val count = Prefs.tasbihCount
        val target = Prefs.tasbihTarget
        countText.text = com.gprayer.app.core.Digits.of(count)
        totalText.text = getString(R.string.tasbih_total, com.gprayer.app.core.Digits.of(Prefs.tasbihTotal))
        hint.text = when {
            target in 1..count && count % target == 0 -> getString(R.string.tasbih_done)
            else -> getString(R.string.tasbih_hint)
        }
        hint.setTextColor(if (target in 1..count && count % target == 0) palette.gold else palette.muted)
    }
}
