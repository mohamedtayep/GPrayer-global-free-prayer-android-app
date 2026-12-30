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
        const val GROUP_AFTER_PRAYER = 3
        private const val GROUP_RANDOM = 4
    }

    private lateinit var palette: Palette
    private lateinit var beads: TasbihBeadsView
    private lateinit var groupRow: LinearLayout
    private lateinit var dhikrText: TextView
    private lateinit var dhikrSource: TextView
    private lateinit var doneMark: TextView
    private lateinit var scroll: ScrollView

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
        beads = findViewById(R.id.beads)

        // الذكر كامل: النص بيلتف على عرض الكارت، سطور مفتوحة، ولا يوجد قص ولا تمرير جوّه الكارت.
        // اللي بيتمرّر هو الصفحة نفسها لو النص أطول من الشاشة.
        dhikrText.isSingleLine = false
        dhikrText.maxLines = Int.MAX_VALUE
        dhikrText.ellipsize = null
        dhikrText.setHorizontallyScrolling(false)
        dhikrText.breakStrategy = android.graphics.text.LineBreaker.BREAK_STRATEGY_HIGH_QUALITY
        dhikrText.hyphenationFrequency = android.text.Layout.HYPHENATION_FREQUENCY_NONE
        dhikrText.textAlignment = View.TEXT_ALIGNMENT_CENTER
        dhikrText.includeFontPadding = true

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
            GROUP_AFTER_PRAYER to getString(R.string.tasbih_group_after_prayer),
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
     * الخمس بلاطات بتتقاسم صف واحد. مع خط النظام الكبير الكلمة بتبقى أعرض من نصيبها،
     * فالحجم بينزل لحد ما **النص كله** يدخل في سطرين — مش لحد ما أوسع كلمة تدخل،
     * لأن «أذكار بعد الصلاة» كان بيدخل كلمة في كل سطر ويطلع تلاتة (عيب ٣٠ ديسمبر).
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
                if (lineCountFor(chip, inner) <= 2) break
                chip.setTextSize(android.util.TypedValue.COMPLEX_UNIT_PX, chip.textSize * 0.94f)
            }
            if (chip.textSize != before) chip.requestLayout()
        }
    }

    /** كم سطر هياخد النص ده بالخط الحالي لو عرضه [width] — نفس تقسيم TextView بالظبط. */
    private fun lineCountFor(chip: TextView, width: Int): Int = runCatching {
        android.text.StaticLayout.Builder
            .obtain(chip.text, 0, chip.text.length, chip.paint, width.coerceAtLeast(1))
            .setIncludePad(false)
            .build()
            .lineCount
    }.getOrDefault(1)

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
            GROUP_AFTER_PRAYER -> AdhkarSets.afterPrayer(this)
            else -> AdhkarSets.all(this)
        }
        if (items.isEmpty()) return
        index = if (group == GROUP_RANDOM) pickRandom() else Prefs.tasbihIndexIn(group) % items.size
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
     * الذكر يظهر كامل: لا يوجد قص، ولا يوجد تصغير خط عشان «يدخل».
     * الكارت بياخد طول النص بالظبط، ولو النص أطول من الشاشة الصفحة تتمركّل.
     */
    private fun fitDhikrText() {
        dhikrText.maxLines = Int.MAX_VALUE
        dhikrText.ellipsize = null
    }

    private fun show() {
        val item = items.getOrNull(index) ?: return
        dhikrText.text = breakable(item.text)
        // أرقام السطر (اسم الكتاب + رقم الذكر) بالعربي-الهندي زي باقي الواجهة
        dhikrSource.text = getString(R.string.tasbih_source_line, Digits.of(item.source), timesText(item.count))
        // the drawn beads follow the saved count: leaving the screen and coming back
        // must not paint a fresh chain while the middle still says "1/3"
        beads.count = Prefs.tasbihBead
        beads.locked = false
        doneMark.visibility = if (doneToday()) View.VISIBLE else View.GONE
        scroll.post {
            scroll.scrollTo(0, 0)
            fitDhikrText()
        }
        paintCount()
    }

    /**
     * أي مسافة غير قابلة للكسر (NBSP وما شابهها) بتتحوّل لمسافة عادية.
     * من غير كده السطر مالوش مكان يتكسر فيه، فبيطلع سطر واحد أطول من الشاشة ومقطوع من الجناب.
     */
    private fun breakable(raw: String): String = raw
        .replace('\u00A0', ' ')
        .replace('\u202F', ' ')
        .replace('\u2007', ' ')
        .replace('\u2009', ' ')
        .replace(Regex("[ \\t]{2,}"), " ")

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

    /** اليوم بتوقيت **المكان المحفوظ**، مش توقيت الجهاز (بند ٣٨). */
    private fun today(): String {
        val now = runCatching { java.time.ZonedDateTime.now(Prefs.zone()) }
            .getOrElse { java.time.ZonedDateTime.now() }
        return now.toLocalDate().toString()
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
        if (Prefs.tasbihBead >= item.count) {
            finished()
            // قرار محمد (٣٠ ديسمبر): الضغطة اللي تكمّل العدد المطلوب هي نفسها اللي تنقل
            // للذكر اللي بعده — مفيش ضغطة زيادة. (كان بيحتاج ضغطة تانية عشان advance،
            // فذكر مرة واحدة كان محتاج ضغطتين، و٣ مرات محتاج ٤.)
            // الذكر العشوائي بيفضل بمهلة ٩٠٠ms عشان المستخدم يشوف إنه خلّص.
            if (Prefs.tasbihGroup != GROUP_RANDOM) advance()
        }
    }

    private fun advance() {
        if (items.isEmpty()) return
        root.removeCallbacks(autoAdvance)
        index = if (Prefs.tasbihGroup == GROUP_RANDOM) pickRandom() else (index + 1) % items.size
        if (Prefs.tasbihGroup == GROUP_RANDOM) Prefs.tasbihRandomIndex = index
        else Prefs.setTasbihIndexIn(Prefs.tasbihGroup, index)
        Prefs.tasbihBead = 0
        show()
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
        if (Prefs.tasbihGroup == GROUP_RANDOM) Prefs.tasbihRandomIndex = index
        else Prefs.setTasbihIndexIn(Prefs.tasbihGroup, index)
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
                    // النص مش بيتقص خلاص، فالضغطة على النص بتعدّ زي أي ضغطة على الصفحة
                    count()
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
