package com.gprayer.app.ui

import android.graphics.drawable.GradientDrawable
import android.os.Bundle
import android.view.Gravity
import android.view.WindowManager
import android.widget.ImageButton
import android.widget.LinearLayout
import android.widget.TextView
import com.gprayer.app.R
import com.gprayer.app.core.Digits
import com.gprayer.app.core.Fonts
import com.gprayer.app.core.Palette
import com.gprayer.app.core.Prefs
import com.gprayer.app.ui.views.TasbihBeadsView

/**
 * The tasbih: a chain of 33 beads drawn in code, turning under a tassel that stays put.
 *
 * The screen is the tasbih and nothing else - the dhikr and the round inside the circle, the
 * target under it, and the tassel, which is held for a second to clear the count. Everything
 * the reader set last time (bead, round, dhikr, target) comes back as it was.
 */
class TasbihActivity : BaseActivity() {

    private companion object {
        val DHIKR = intArrayOf(
            R.string.tasbih_dhikr_1,
            R.string.tasbih_dhikr_2,
            R.string.tasbih_dhikr_3,
            R.string.tasbih_dhikr_4,
            R.string.tasbih_dhikr_5
        )

        /** The targets offered under the circle; 0 is the free count, which never ends. */
        val TARGETS = intArrayOf(33, 99, 100, 0)
    }

    private lateinit var palette: Palette
    private lateinit var beads: TasbihBeadsView
    private lateinit var targetRow: LinearLayout
    private lateinit var hint: TextView

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_tasbih)
        // SPEC: the tasbih is used with the hand busy, so the screen stays awake while it is open.
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        palette = Palette.of(this)
        applyPaletteToStatusBar()

        findViewById<ImageButton>(R.id.btnBack).apply {
            setColorFilter(palette.text)
            setOnClickListener { finish() }
        }
        Fonts.headline(findViewById(R.id.screenTitle), this)

        beads = findViewById(R.id.beads)
        targetRow = findViewById(R.id.targetRow)
        hint = findViewById(R.id.hintText)
        Fonts.body(hint, this)
        hint.setTextColor(palette.muted)

        beads.palette = palette
        beads.count = Prefs.tasbihBead
        beads.locked = reachedTarget(Prefs.tasbihBead)
        beads.onBead = { counted -> onCounted(counted) }
        beads.onRoundComplete = { completeRound() }
        beads.onReset = { clearAll() }
        beads.onSwipe = { step -> moveDhikr(step) }

        buildTargets()
        render()
    }

    // ------------------------------------------------------------------ state

    private fun totalAt(count: Int): Int = (Prefs.tasbihRound - 1) * TasbihBeadsView.BEADS + count

    private fun reachedTarget(count: Int): Boolean {
        val target = Prefs.tasbihTarget
        return target > 0 && totalAt(count) >= target
    }

    private fun onCounted(count: Int) {
        Prefs.tasbihBead = count
        if (reachedTarget(count)) beads.locked = true
        render()
    }

    private fun completeRound() {
        val round = Prefs.tasbihRound
        val target = Prefs.tasbihTarget
        if (target > 0 && round * TasbihBeadsView.BEADS >= target) {
            // The target ends here: the chain stays full and stops counting until it is cleared.
            beads.locked = true
            Prefs.tasbihBead = TasbihBeadsView.BEADS
            render()
            return
        }
        Prefs.tasbihRound = round + 1
        Prefs.tasbihBead = 0
        render()
        // The gold pulse runs around the thread first, then the chain comes back to its start.
        beads.postDelayed({
            beads.count = 0
            beads.locked = false
        }, 640L)
    }

    private fun clearAll() {
        Prefs.tasbihRound = 1
        Prefs.tasbihBead = 0
        beads.locked = false
        beads.count = 0
        render()
    }

    private fun moveDhikr(step: Int) {
        val next = (Prefs.tasbihDhikr + step).mod(DHIKR.size)
        Prefs.tasbihDhikr = next
        render()
    }

    // ------------------------------------------------------------------ view

    private fun render() {
        val count = Prefs.tasbihBead
        val round = Prefs.tasbihRound
        val target = Prefs.tasbihTarget
        beads.dhikrText = getString(DHIKR[Prefs.tasbihDhikr.mod(DHIKR.size)])
        beads.subText = when {
            target > 0 && totalAt(count) >= target -> getString(R.string.tasbih_reached)
            target > 0 -> getString(
                R.string.tasbih_round_of,
                Digits.of(round),
                Digits.of(count),
                Digits.of(target)
            )
            else -> getString(R.string.tasbih_round_free, Digits.of(round), Digits.of(count))
        }
        for (i in 0 until targetRow.childCount) {
            val chip = targetRow.getChildAt(i) as TextView
            paintChip(chip, TARGETS[i] == target)
        }
    }

    private fun buildTargets() {
        targetRow.removeAllViews()
        for (target in TARGETS) {
            val chip = TextView(this)
            chip.text = if (target == 0) getString(R.string.tasbih_free) else Digits.of(target)
            chip.gravity = Gravity.CENTER
            chip.setTextSize(android.util.TypedValue.COMPLEX_UNIT_SP, 15f)
            chip.setPadding(dp(16f), dp(7f), dp(16f), dp(7f))
            chip.maxLines = 1
            Fonts.body(chip, this, isBold = true)
            val params = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            )
            params.marginStart = dp(5f)
            params.marginEnd = dp(5f)
            chip.layoutParams = params
            chip.setOnClickListener {
                Prefs.tasbihTarget = target
                Prefs.tasbihRound = 1
                Prefs.tasbihBead = 0
                beads.locked = false
                beads.count = 0
                render()
            }
            targetRow.addView(chip)
        }
    }

    private fun paintChip(chip: TextView, selected: Boolean) {
        chip.setTextColor(if (selected) palette.gold else palette.muted)
        chip.background = GradientDrawable().apply {
            cornerRadius = dp(16f).toFloat()
            setColor(if (selected) (palette.gold and 0x00FFFFFF) or (0x22 shl 24) else 0x00000000)
            setStroke(dp(1f), if (selected) palette.gold else palette.stroke)
        }
    }

    private fun dp(value: Float): Int = (value * resources.displayMetrics.density).toInt()
}
