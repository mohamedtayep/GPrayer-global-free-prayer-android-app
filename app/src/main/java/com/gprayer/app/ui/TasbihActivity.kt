package com.gprayer.app.ui

import android.os.Build
import android.os.Bundle
import android.os.VibrationEffect
import android.os.Vibrator
import android.view.Gravity
import android.widget.ImageButton
import android.widget.LinearLayout
import android.widget.TextView
import com.gprayer.app.R
import com.gprayer.app.core.Fonts
import com.gprayer.app.core.Palette
import com.gprayer.app.core.Prefs

/** A counter that keeps the running total and buzzes on every tap. */
class TasbihActivity : BaseActivity() {

    private lateinit var palette: Palette
    private lateinit var countText: TextView
    private lateinit var totalText: TextView
    private lateinit var hint: TextView
    private lateinit var targetRow: LinearLayout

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
                Prefs.tasbihCount = 0
                render()
            }
        }
        buildTargets()
        render()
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

    private fun addOne() {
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
