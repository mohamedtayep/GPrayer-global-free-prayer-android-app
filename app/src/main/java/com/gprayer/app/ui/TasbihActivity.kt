package com.gprayer.app.ui

import android.graphics.drawable.GradientDrawable
import android.text.TextUtils
import android.os.Bundle
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.WindowManager
import android.widget.ImageButton
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import com.gprayer.app.R
import com.gprayer.app.core.AdhkarSets
import com.gprayer.app.core.Digits
import com.gprayer.app.core.Fonts
import com.gprayer.app.core.Palette
import com.gprayer.app.core.Prefs
import com.gprayer.app.core.TasbihDhikr
import com.gprayer.app.ui.views.TasbihBeadsView

/**
 * The tasbih: the remembrance written in full, the counter under it, and three sets to walk.
 *
 * The screen counts, not the bead: the whole page is the target. Swiping sideways moves to the
 * next remembrance, and the set itself is chosen on the line above the words.
 */
class TasbihActivity : BaseActivity(), BottomNav.Tabbed {

    /** الشاشة بتعلن تابها بنفسها؛ البار بيقرأ منها مش بيحسبه */
    override val tab = BottomNav.LIBRARY


    companion object {
        /** The set the screen opens on, so a reminder can land on the right adhkar. */
        const val EXTRA_GROUP = "tasbih_group"

        const val GROUP_MORNING = 0
        const val GROUP_EVENING = 1
        const val GROUP_SLEEP = 2
        private const val GROUP_RANDOM = 3
    }

    private lateinit var palette: Palette
    private lateinit var beads: TasbihBeadsView
    private lateinit var groupRow: LinearLayout
    private lateinit var dhikrText: TextView
    private lateinit var dhikrSource: TextView
    private lateinit var doneMark: TextView
    private lateinit var scroll: ScrollView

    // نص الذكر بيتقص عند حد سطور كاملة وبعدها «…»؛ الضغط عليه يفتحه كامل
    private var dhikrExpanded = false
    private var dhikrTruncated = false
    private var lastFitHeight = -1
    private lateinit var root: View

    private var items: List<TasbihDhikr> = emptyList()
    private var index = 0

    private var downX = 0f
    private var downY = 0f
    private var swiped = false
    private var onControls = false

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_tasbih)
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        palette = Palette.of(this)
        applyPaletteToStatusBar()

        findViewById<ImageButton>(R.id.btnBack).apply {
            setColorFilter(palette.text)
            setOnClickListener { finish() }
        }
        Fonts.headline(findViewById(R.id.screenTitle), this)

        root = findViewById(R.id.tasbihRoot)
        groupRow = findViewById(R.id.groupRow)
        dhikrText = findViewById(R.id.dhikrText)
        dhikrSource = findViewById(R.id.dhikrSource)
        doneMark = findViewById(R.id.doneMark)
        scroll = findViewById(R.id.dhikrScroll)
        scroll.addOnLayoutChangeListener { _, _, _, _, _, _, _, _, _ -> fitDhikrText() }
        beads = findViewById(R.id.beads)

        Fonts.body(dhikrText, this)
        Fonts.body(dhikrSource, this)
        Fonts.body(doneMark, this)
        dhikrText.setTextColor(palette.text)
        // سطر «حصن المسلم — الذكر ١» كان باهت لدرجة إنه بيتقري غلط، فبقى لون النص نفسه
        dhikrSource.setTextColor(palette.text)
        doneMark.setTextColor(palette.accent)
        beads.palette = palette
        beads.interactive = false
        beads.centreScale = 1.9f

        findViewById<TextView>(R.id.btnReset).apply {
            setTextColor(palette.accent)
            background = android.graphics.drawable.GradientDrawable().apply {
                cornerRadius = dp(12f).toFloat()
                setColor(0x00000000)
                setStroke(Math.max(1, dp(1f)), palette.accent)
            }
            Fonts.body(this, this@TasbihActivity, isBold = true)
            setOnClickListener { reset() }
        }

        buildGroups()
        loadSet(intent.getIntExtra(EXTRA_GROUP, Prefs.tasbihGroup))
    }

    // ------------------------------------------------------------------ sets

    private fun buildGroups() {
        groupRow.removeAllViews()
        for ((group, label) in listOf(
            GROUP_MORNING to getString(R.string.tasbih_group_morning),
            GROUP_EVENING to getString(R.string.tasbih_group_evening),
            GROUP_SLEEP to getString(R.string.tasbih_group_sleep),
            GROUP_RANDOM to getString(R.string.tasbih_group_random)
        )) {
            val chip = TextView(this)
            chip.text = label
            chip.textSize = 11.5f
            chip.gravity = Gravity.CENTER
            chip.setPadding(dp(6f), dp(7f), dp(6f), dp(7f))
            // a long label wraps to a second line instead of being cut off
            chip.maxLines = 2
            chip.includeFontPadding = false
            Fonts.body(chip, this, isBold = true)
            // four sets share the row: equal widths, so none of them is cut off at the edge
            val params = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
            params.marginStart = dp(3f)
            params.marginEnd = dp(3f)
            chip.layoutParams = params
            chip.setOnClickListener { loadSet(group) }
            groupRow.addView(chip)
        }
        paintGroups()
        // once the row knows its width, shrink the labels if the system font is large
        groupRow.addOnLayoutChangeListener { _, _, _, _, _, _, _, _, _ -> fitChips() }
    }

    /**
     * Four labels share one row. With a large system font a word can grow wider than
     * its share of the row, so the size comes down until the widest word fits: no
     * label is ever cut off at the edge, whatever the phone width or font scale.
     */
    /** للاختبارات: يشغّل ملاءمة النص على اللي معروض دلوقتي */
    internal fun fitTextForTest() = fitDhikrText()

    internal fun fitChips() {
        val count = groupRow.childCount
        if (count == 0) return
        val rowWidth = groupRow.width - groupRow.paddingStart - groupRow.paddingEnd
        if (rowWidth <= 0) return
        val inner = rowWidth / count - dp(6f) - dp(12f)
        if (inner <= 0) return
        for (i in 0 until count) {
            val chip = groupRow.getChildAt(i) as TextView
            val before = chip.textSize
            var guard = 0
            while (guard++ < 60) {
                val widest = chip.text.split(' ').maxOfOrNull { chip.paint.measureText(it) } ?: 0f
                if (widest <= inner) break
                chip.setTextSize(android.util.TypedValue.COMPLEX_UNIT_PX, chip.textSize * 0.94f)
            }
            if (chip.textSize != before) chip.requestLayout()
        }
    }

    private fun paintGroups() {
        val current = Prefs.tasbihGroup
        for (i in 0 until groupRow.childCount) {
            val chip = groupRow.getChildAt(i) as TextView
            val selected = i == current
            chip.setTextColor(if (selected) palette.gold else palette.muted)
            chip.background = GradientDrawable().apply {
                cornerRadius = dp(14f).toFloat()
                setColor(if (selected) (palette.gold and 0x00FFFFFF) or (0x1F shl 24) else 0x00000000)
                setStroke(dp(1f), if (selected) palette.gold else palette.stroke)
            }
        }
    }

    private fun loadSet(group: Int) {
        Prefs.tasbihGroup = group
        items = when (group) {
            GROUP_MORNING -> AdhkarSets.morning(this)
            GROUP_EVENING -> AdhkarSets.evening(this)
            GROUP_SLEEP -> AdhkarSets.sleep(this)
            else -> AdhkarSets.all(this)
        }
        if (items.isEmpty()) return
        index = if (group == GROUP_RANDOM) pickRandom() else Prefs.tasbihIndex % items.size
        paintGroups()
        show()
    }

    /** A random remembrance that is never the one already on screen. */
    private fun pickRandom(): Int {
        if (items.size <= 1) return 0
        var next = index
        var guard = 0
        while (next == index && guard < 24) {
            next = (Math.random() * items.size).toInt().coerceIn(0, items.size - 1)
            guard++
        }
        Prefs.tasbihRandomIndex = next
        return next
    }

    // ------------------------------------------------------------------ screen

    /**
     * نص الذكر: عدد سطور كاملة بالظبط اللي بيسع المساحة، وآخر سطر بينتهي بـ«…».
     * مفيش سطر بيتقطع نصّه، والضغط على النص يفتحه كامل ويرجّعه تاني.
     */
    private var textWeight = 4f

    /**
     * SPEC (136): الذكر يظهر كامل من غير سكرول.
     * بنقيس النص عند أحجام مختلفة من ٢٢sp لـ١٦sp ونختار أكبر حجم يدخل في المساحة.
     * لو لسه مش داخل عند ١٦sp، بناخد مساحة من السبحة (وزن النص ٥ ثم ٦ من ٩) بدل السكرول.
     */
    private fun fitDhikrText() {
        val width = scroll.width - scroll.paddingLeft - scroll.paddingRight -
            dhikrText.paddingLeft - dhikrText.paddingRight
        val available = scroll.height - scroll.paddingTop - scroll.paddingBottom
        if (width <= 0 || available <= 0) return
        dhikrText.maxLines = Int.MAX_VALUE
        dhikrText.ellipsize = null
        dhikrTruncated = false
        dhikrExpanded = true

        val sourceH = if (dhikrSource.visibility == View.VISIBLE) dhikrSource.height else 0
        var size = 22f
        var fits = false
        while (size >= 16f) {
            dhikrText.setTextSize(android.util.TypedValue.COMPLEX_UNIT_SP, size)
            dhikrText.measure(
                View.MeasureSpec.makeMeasureSpec(width, View.MeasureSpec.EXACTLY),
                View.MeasureSpec.makeMeasureSpec(0, View.MeasureSpec.UNSPECIFIED)
            )
            if (dhikrText.measuredHeight + sourceH <= available) { fits = true; break }
            size -= 1f
        }
        if (!fits && textWeight < 6f) {
            // السبحة بتصغر شوية والذكر بياخد الباقي
            textWeight += 1f
            applyWeights()
            scroll.post { fitDhikrText() }
        }
    }

    /** أوزان المساحة: النص والسبحة بيتقاسموا الشاشة ٩ أجزاء */
    private fun applyWeights() {
        val parent = scroll.parent as? android.widget.LinearLayout ?: return
        (scroll.layoutParams as? android.widget.LinearLayout.LayoutParams)?.let {
            it.weight = textWeight
            scroll.layoutParams = it
        }
        val beadsParent = (findViewById<View>(R.id.beads)?.parent as? View)?.parent as? View
        val beadsBox = findViewById<View>(R.id.beads)
        if (beadsBox != null) {
            var v: View? = beadsBox
            while (v != null && v.parent !== parent) v = v.parent as? View
            (v?.layoutParams as? android.widget.LinearLayout.LayoutParams)?.let {
                it.weight = 9f - textWeight
                v.layoutParams = it
            }
        }
    }

    private fun inDhikrText(rawX: Float, rawY: Float): Boolean {
        val loc = IntArray(2)
        dhikrText.getLocationOnScreen(loc)
        return rawX >= loc[0] && rawX <= loc[0] + dhikrText.width &&
            rawY >= loc[1] && rawY <= loc[1] + dhikrText.height
    }

    private fun show() {
        val item = items.getOrNull(index) ?: return
        dhikrExpanded = false
        dhikrText.text = item.text
        // أرقام السطر (اسم الكتاب + رقم الذكر) بالعربي-الهندي زي باقي الواجهة
        dhikrSource.text = getString(R.string.tasbih_source_line, Digits.of(item.source), timesText(item.count))
        // the drawn beads follow the saved count: leaving the screen and coming back
        // must not paint a fresh chain while the middle still says "1/3"
        beads.count = Prefs.tasbihBead
        beads.locked = false
        doneMark.visibility = if (doneToday()) View.VISIBLE else View.GONE
        scroll.post {
            scroll.scrollTo(0, 0)
            lastFitHeight = -1
            fitDhikrText()
        }
        paintCount()
    }

    /** «تُقال ٣ مرات» / «تُقال ٣٣ مرة» — العدد اللي العدّاد فعلاً بيقف عنده، بصيغة عربية سليمة. */
    private fun timesText(count: Int): String = when {
        count == 1 -> getString(R.string.tasbih_times_once)
        count == 2 -> getString(R.string.tasbih_times_twice)
        count in 3..10 -> getString(R.string.tasbih_times_few, Digits.of(count))
        else -> getString(R.string.tasbih_times_many, Digits.of(count))
    }

    private fun paintCount() {
        val item = items.getOrNull(index) ?: return
        // SPEC: the middle of the chain says "0/3", not a bare zero - a lone zero in Arabic
        // script is a dot, and a dot does not tell the reader where they stand.
        // «١ من ٣» بدل «١/٣»: الشرطة المائلة مش بتقول إن ١ عدّ و٣ هو الهدف
        beads.dhikrText = getString(
            R.string.tasbih_count_of, Digits.of(Prefs.tasbihBead), Digits.of(item.count)
        )
        beads.subText = ""
    }

    private fun doneToday(): Boolean = Prefs.tasbihDoneDate == today()

    private fun today(): String {
        val c = java.util.Calendar.getInstance()
        return "${c.get(java.util.Calendar.YEAR)}-${c.get(java.util.Calendar.MONTH) + 1}-${c.get(java.util.Calendar.DAY_OF_MONTH)}"
    }

    // ------------------------------------------------------------------ counting

    private fun count() {
        val item = items.getOrNull(index) ?: return
        if (Prefs.tasbihBead >= item.count) {
            // the remembrance is finished: the next tap carries on to the next one
            advance()
            return
        }
        Prefs.tasbihBead = Prefs.tasbihBead + 1
        beads.count = Prefs.tasbihBead
        root.performHapticFeedback(android.view.HapticFeedbackConstants.VIRTUAL_KEY)
        paintCount()
        if (Prefs.tasbihBead >= item.count) finished()
    }

    private fun advance() {
        if (items.isEmpty()) return
        root.removeCallbacks(autoAdvance)
        index = if (Prefs.tasbihGroup == GROUP_RANDOM) pickRandom() else (index + 1) % items.size
        if (Prefs.tasbihGroup == GROUP_RANDOM) Prefs.tasbihRandomIndex = index else Prefs.tasbihIndex = index
        Prefs.tasbihBead = 0
        show()
    }

    /** زر النقص: يرجع خطوة واحدة، ولو العدد صفر بيفضل صفر. */
    private fun decrement() {
        if (Prefs.tasbihBead <= 0) return
        Prefs.tasbihBead = Prefs.tasbihBead - 1
        beads.count = Prefs.tasbihBead
        root.performHapticFeedback(android.view.HapticFeedbackConstants.VIRTUAL_KEY)
        paintCount()
    }

    private fun reset() {
        Prefs.tasbihBead = 0
        beads.count = 0
        beads.invalidate()
        paintCount()
        // تأكيد مرئي: الضغطة لازم ترد بحاجة، حتى لو الشاشة زي ما هي
        android.widget.Toast.makeText(this, R.string.tasbih_reset_done, android.widget.Toast.LENGTH_SHORT).show()
        root.performHapticFeedback(android.view.HapticFeedbackConstants.LONG_PRESS)
    }

    private val autoAdvance = Runnable {
        if (Prefs.tasbihGroup == GROUP_RANDOM) advance()
    }

    private fun finished() {
        Prefs.tasbihDoneDate = today()
        doneMark.visibility = View.VISIBLE
        root.performHapticFeedback(android.view.HapticFeedbackConstants.LONG_PRESS)
        if (Prefs.tasbihGroup == GROUP_RANDOM) root.postDelayed(autoAdvance, 900L)
    }

    private fun next(step: Int) {
        if (items.isEmpty()) return
        index = ((index + step) % items.size + items.size) % items.size
        if (Prefs.tasbihGroup == GROUP_RANDOM) Prefs.tasbihRandomIndex = index else Prefs.tasbihIndex = index
        Prefs.tasbihBead = 0
        show()
    }

    /**
     * Every touch on the page is counted here, before any child sees it.
     *
     * The scroll view fills the screen, so an OnClickListener on the root never fired: the
     * scroll view took the tap and the counter stood still. Listening at the window level
     * means the page counts wherever the finger lands, the chips and the back button still
     * work, and a sideways drag changes the remembrance.
     */
    override fun dispatchTouchEvent(event: MotionEvent): Boolean {
        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                downX = event.x
                downY = event.y
                swiped = false
                onControls = inControls(event.rawX, event.rawY)
            }
            MotionEvent.ACTION_UP -> {
                val dx = event.x - downX
                val dy = event.y - downY
                val sideways = kotlin.math.abs(dx) > dp(46f) && kotlin.math.abs(dx) > kotlin.math.abs(dy)
                if (sideways) {
                    if (!swiped) {
                        swiped = true
                        next(if (dx < 0f) 1 else -1)
                    }
                } else if (!onControls && kotlin.math.abs(dx) < dp(20f) && kotlin.math.abs(dy) < dp(20f)) {
                    // النص المقطوع: الضغطة بتفتحه كامل بدل ما تعدّ
                    if (inDhikrText(event.rawX, event.rawY) && (dhikrTruncated || dhikrExpanded)) {
                        dhikrExpanded = !dhikrExpanded
                        lastFitHeight = -1
                        fitDhikrText()
                        scroll.scrollTo(0, 0)
                    } else {
                        count()
                    }
                }
            }
        }
        return super.dispatchTouchEvent(event)
    }

    /** The chips, the back button and the reset chip answer for themselves. */
    private fun inControls(rawX: Float, rawY: Float): Boolean {
        val views = listOfNotNull(groupRow, findViewById<View?>(R.id.btnBack), findViewById<View?>(R.id.btnReset))
        for (v in views) {
            val loc = IntArray(2)
            v.getLocationOnScreen(loc)
            if (rawX >= loc[0] && rawX <= loc[0] + v.width && rawY >= loc[1] && rawY <= loc[1] + v.height) return true
        }
        return false
    }

    private fun dp(value: Float): Int = (value * resources.displayMetrics.density).toInt()
}
