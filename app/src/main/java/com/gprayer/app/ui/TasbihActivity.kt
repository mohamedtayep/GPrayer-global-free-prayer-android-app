package com.gprayer.app.ui

import android.os.Build
import android.os.Bundle
import android.os.VibrationEffect
import android.os.Vibrator
import android.view.Gravity
import android.widget.ImageButton
import android.view.ViewGroup
import android.widget.LinearLayout
import android.widget.TextView
import com.gprayer.app.R
import com.gprayer.app.core.AdhkarRepository
import com.gprayer.app.core.Fonts
import com.gprayer.app.core.Palette
import com.gprayer.app.core.Prefs

/** A counter that keeps the running total and buzzes on every tap. */
class TasbihActivity : BaseActivity() {

    private lateinit var dhikrText: TextView
    private var positionText: TextView? = null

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
        buildDhikrRow()
        buildTargets()
        render()
    }

    /** SPEC: the tasbih is not a bare counter - the adhkar are chosen from inside it. */
    private fun buildDhikrRow() {
        val density = resources.displayMetrics.density
        val row = LinearLayout(this)
        row.orientation = LinearLayout.HORIZONTAL
        row.gravity = Gravity.CENTER_VERTICAL
        row.setPadding((18 * density).toInt(), (4 * density).toInt(), (18 * density).toInt(), (8 * density).toInt())

        val pick = TextView(this)
        pick.text = getString(R.string.tasbih_pick)
        pick.textSize = 15f
        pick.gravity = Gravity.CENTER
        pick.typeface = Fonts.bold(this)
        pick.setTextColor(palette.gold)
        pick.setBackgroundResource(R.drawable.chip_bg)
        pick.setPadding((20 * density).toInt(), 0, (20 * density).toInt(), 0)
        pick.setOnClickListener { showDhikrPicker() }
        row.addView(pick, LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, (46 * density).toInt()))

        // SPEC: the dhikr being counted is the subject of the screen, so it sits in a card of
        // its own in a readable size, not as a grey caption beside the button.
        dhikrText = TextView(this)
        dhikrText.textSize = 18f
        dhikrText.gravity = Gravity.CENTER
        dhikrText.setTextColor(palette.text)
        dhikrText.setPadding((16 * density).toInt(), (14 * density).toInt(), (16 * density).toInt(), (14 * density).toInt())
        dhikrText.setBackgroundResource(R.drawable.chip_bg)
        dhikrText.maxLines = 4
        Fonts.headline(dhikrText, this)

        val position = TextView(this)
        position.textSize = 13f
        position.gravity = Gravity.CENTER
        position.setTextColor(palette.muted)
        position.setPadding(0, (6 * density).toInt(), 0, 0)
        Fonts.body(position, this)
        positionText = position
        val root = findViewById<ViewGroup>(android.R.id.content).getChildAt(0) as? ViewGroup ?: return
        root.addView(row, minOf(1, root.childCount))
        val cardLp = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT)
        cardLp.marginStart = (18 * density).toInt()
        cardLp.marginEnd = (18 * density).toInt()
        cardLp.topMargin = (6 * density).toInt()
        root.addView(dhikrText, minOf(2, root.childCount), cardLp)
        val posLp = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT)
        posLp.topMargin = (2 * density).toInt()
        root.addView(position, minOf(3, root.childCount), posLp)
        showDhikr()
    }

    /** The dhikr of the moment: a chapter's items are counted one after another. */
    private fun currentItem(): com.gprayer.app.core.DhikrItem? {
        val chapter = AdhkarRepository.chapter(this, Prefs.tasbihChapter) ?: return null
        return chapter.items.getOrNull(Prefs.tasbihIndex)
    }

    private fun showDhikr() {
        val chapter = AdhkarRepository.chapter(this, Prefs.tasbihChapter)
        val item = currentItem()
        dhikrText.text = when {
            item != null -> item.text
            chapter != null -> getString(R.string.tasbih_chapter_done)
            else -> getString(R.string.tasbih_hint)
        }
        // The line under the card says where in the chapter the reader stands and the repeats.
        val text = if (chapter != null && item != null) {
            getString(
                R.string.tasbih_position,
                com.gprayer.app.core.Digits.of(Prefs.tasbihIndex + 1),
                com.gprayer.app.core.Digits.of(chapter.items.size),
                com.gprayer.app.core.Digits.of(item.repeat.coerceAtLeast(1))
            )
        } else {
            ""
        }
        positionText?.text = text
    }

    private fun showDhikrPicker() {
        val chapters = AdhkarRepository.chapters(this)
        if (chapters.isEmpty()) return
        val titles = chapters.map { it.title }.toTypedArray()
        androidx.appcompat.app.AlertDialog.Builder(this)
            .setTitle(R.string.tasbih_pick)
            .setItems(titles) { _, which ->
                Prefs.tasbihChapter = chapters[which].id
                Prefs.tasbihCount = 0
                showDhikr()
                render()
            }
            .show()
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
     * SPEC: a chapter is counted dhikr by dhikr. Reaching a dhikr's own repeat count moves the
     * tasbih to the next one by itself, so a whole set of adhkar is walked with the counter only.
     */
    private fun advanceChapterIfDone() {
        val item = currentItem() ?: return
        val target = item.repeat.coerceAtLeast(1)
        if (Prefs.tasbihCount >= target) {
            Prefs.tasbihIndex = Prefs.tasbihIndex + 1
            Prefs.tasbihCount = 0
            showDhikr()
        }
    }

    private fun addOne() {
        Prefs.tasbihCount = Prefs.tasbihCount + 1
        Prefs.tasbihTotal = Prefs.tasbihTotal + 1
        buzz()
        // A chapter counts itself on: each dhikr hands over to the next at its own repeat count.
        advanceChapterIfDone()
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
