package com.gprayer.app.ui

import android.content.Context
import android.graphics.drawable.GradientDrawable
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import com.gprayer.app.R
import com.gprayer.app.core.Fonts
import com.gprayer.app.core.Symbols
import com.gprayer.app.core.Palette

/**
 * SPEC: the reading screen carries no buttons and no menus. Everything lives in this one panel,
 * which the reader opens and hides: a handle at its top, a title, and eight cells in two rows.
 * Each cell opens its own screen; the panel itself only chooses.
 *
 * The shape is fixed by the approved design: two rows of four, cells 104dp tall, icons 22dp,
 * the panel's top corners rounded, the sheet sliding from the foot of the page.
 */
internal class ReaderPanel(
    private val context: Context,
    private val palette: Palette,
    private val onCell: (Int) -> Unit,
    private val onHandle: () -> Unit = {},
    private val onDisplay: (Int) -> Unit = {},
    private val reciters: () -> List<com.gprayer.app.core.QuranAudio.Reciter> = { emptyList() },
    private val currentReciter: () -> String = { "" },
    private val onReciterPicked: (String) -> Unit = {},
    // بند ١٨ (3.0.0): خيارات القراءة (صفحة/تمرير مستمر/قراءة كبيرة) مكانها الدرج بس —
    // الإعدادات مابقتش تعرضها، وبقى فيها سطر واحد بيفتح الدرج ده.
    private val onMode: (Int) -> Unit = {},
    private val currentMode: () -> Int = { 0 },
    // بند ك (٣١ ديسمبر): الدرج بقى مكوّن واحد للوضعين — نفس المجموعات ونفس الترتيب
    // (التنقل · القراءة · الصوت). الوضع اللي مش بيدعم صف بيخفيه: وضع الصور مالوش
    // «وضع القراءة» النصي، فالسطر ده مبيتبنيش أصلاً بدل ما يبان وهو مش شغال.
    private val imageMode: Boolean = false,
    /** القيمة الحالية اللي بتظهر جنب اسم الصف (الجزء، الصفحة، التكرار…). */
    private val cellValue: (Int) -> String = { "" },
    /** صف زيادة في مجموعة القراءة — درج الصور بيحط فيه عدّاد السكرول التلقائي. */
    private val extraReadingRow: (() -> View)? = null,
    // بند ٢٣ (من المراجعة): مفتاحان كانوا في Prefs من غير أي صف بيوصلهم:
    // شريط التلاوة، وتقليل الحركة. بقوا صفّين في مجموعة القراءة.
    private val showRecitationBar: () -> Boolean = { true },
    private val onShowRecitationBar: (Boolean) -> Unit = {},
    private val reduceMotionOn: () -> Boolean = { false },
    private val onReduceMotion: (Boolean) -> Unit = {}
) {

    /** يقفل قائمة القرّاء المنسدلة — بينده لما المستخدم يدوس برة سطر القرّاء. */
    private var collapseReciters: (() -> Unit)? = null

    companion object {
        // الترجمة اتشالت: لا يوجد خلية ليها، والفهارس اللي بعدها نزلت واحد.
        // SPEC (محمد): الدرج ٧ خلايا بس — لا يوجد تكرار مع الفقاعة ولا صفوف عرض
        const val CELL_MUSHAF = 0
        const val CELL_SEARCH = 1
        const val CELL_INDEX = 2
        const val CELL_RECITER = 3
        const val CELL_MARKS = 4
        const val CELL_AUTOSCROLL = 5
        const val CELL_REPEAT = 6
        const val COUNT = 7

        // قسم «العرض» المطوي في آخر الدرج
        const val DISPLAY_MODE = 0
        const val DISPLAY_FONT = 1
        const val DISPLAY_SPEED = 2
        const val DISPLAY_DIRECTION = 3
        const val DISPLAY_NIGHT = 4
    }

    private fun dp(value: Float): Int =
        (value * context.resources.displayMetrics.density + 0.5f).toInt()

    /** The panel's own view: the handle, the title, and the eight cells. */
    fun build(): View {
        val panel = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            background = GradientDrawable().apply {
                cornerRadii = floatArrayOf(
                    dp(26f).toFloat(), dp(26f).toFloat(),
                    dp(26f).toFloat(), dp(26f).toFloat(),
                    0f, 0f, 0f, 0f
                )
                setColor(palette.card)
            }
            setPadding(dp(18f), dp(14f), dp(18f), dp(20f))
        }
        panel.addView(handle())
        panel.addView(header())
        panel.addView(rows())
        // لمسة برة سطر القرّاء بتقفل القائمة المنسدلة (طلب محمد)
        panel.isClickable = true
        panel.setOnClickListener { collapseReciters?.invoke() }
        return panel
    }

    /**
     * بند ك (٣١ ديسمبر): الصفوف بمجموعاتها — نفس الترتيب في الوضعين:
     * التنقل · القراءة · الصوت. القارئ النصي بيضيف «وضع القراءة»، وقارئ الصور بيضيف
     * عدّاد السكرول بدله. المكوّن واحد، فالفرق بين الوضعين بقى في البيانات مش في الكود.
     */
    fun rows(): View {
        val column = LinearLayout(context).apply { orientation = LinearLayout.VERTICAL }
        column.addView(groupTitle(R.string.drawer_group_nav))
        for (cell in intArrayOf(CELL_MUSHAF, CELL_INDEX, CELL_MARKS, CELL_SEARCH)) {
            column.addView(rowItem(cell))
        }
        column.addView(groupTitle(R.string.drawer_group_reading))
        if (!imageMode) column.addView(modeRow())
        extraReadingRow?.let { column.addView(it()) }
        column.addView(rowItem(CELL_AUTOSCROLL))
        column.addView(rowItem(CELL_REPEAT))
        column.addView(
            toggleRow(R.string.drawer_recitation_bar, showRecitationBar()) { onShowRecitationBar(it) }
        )
        column.addView(
            toggleRow(R.string.sheet_setting_reduce_motion, reduceMotionOn()) { onReduceMotion(it) }
        )
        column.addView(groupTitle(R.string.drawer_group_audio))
        column.addView(rowItem(CELL_RECITER))
        return column
    }

    /** صف بمفتاح (لمبة) — نفس مقاسات صفوف الدرج، والمفتاح هو الحالة. */
    private fun toggleRow(titleRes: Int, on: Boolean, onChange: (Boolean) -> Unit): View {
        val row = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(15f), dp(16f), dp(15f), dp(16f))
            isClickable = true
            isFocusable = true
        }
        row.addView(TextView(context).apply {
            text = context.getString(titleRes)
            textSize = 14.5f
            setTextColor(palette.text)
            gravity = Gravity.START or Gravity.CENTER_VERTICAL
            Fonts.body(this, context)
        }, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
        val lamp = com.gprayer.app.ui.views.LampSwitchView(context).apply {
            isChecked = on
            onToggle = { value -> onChange(value) }
        }
        row.addView(lamp, LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT
        ).apply { marginStart = dp(10f) })
        row.setOnClickListener { lamp.performClick() }
        return row
    }

    /** عنوان مجموعة صغير — نفس شكل عنوان درج قارئ الصور بالحرف. */
    private fun groupTitle(titleRes: Int): View = TextView(context).apply {
        text = context.getString(titleRes)
        textSize = 11.5f
        setTextColor(palette.muted)
        gravity = Gravity.START
        setPadding(dp(8f), dp(10f), dp(8f), dp(6f))
        Fonts.body(this, context, isBold = true)
    }

    /**
     * بند ١٨ (3.0.0): «وضع القراءة» جوه الدرج — تلات خيارات في سطر واحد، المختار بالذهبي.
     * نفس الخيارات اللي كانت في كارت «القرآن والقراءة» في الإعدادات، واتشالت من هناك.
     */
    private fun modeRow(): View {
        val wrap = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(6f), dp(10f), dp(6f), dp(4f))
        }
        wrap.addView(TextView(context).apply {
            text = context.getString(R.string.reading_mode_title)
            textSize = 12.5f
            setTextColor(palette.muted)
            gravity = Gravity.START or Gravity.CENTER_VERTICAL
            Fonts.body(this, context, isBold = true)
        }, LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT
        ).apply { bottomMargin = dp(6f) })
        val chips = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.START
        }
        val names = arrayOf(
            context.getString(R.string.reading_mode_page),
            context.getString(R.string.reading_mode_continuous),
            context.getString(R.string.reading_mode_large)
        )
        val views = ArrayList<TextView>()
        fun paint() {
            val picked = currentMode()
            views.forEachIndexed { i, v ->
                v.setTextColor(if (i == picked) palette.gold else palette.text)
                Fonts.body(v, context, isBold = i == picked)
            }
        }
        names.forEachIndexed { i, name ->
            val chip = TextView(context).apply {
                text = name
                textSize = 12.5f
                gravity = Gravity.CENTER
                setPadding(dp(10f), dp(8f), dp(10f), dp(8f))
                isClickable = true
                isFocusable = true
                background = GradientDrawable().apply {
                    cornerRadius = dp(10f).toFloat()
                    setColor(palette.card)
                    setStroke(Math.max(1, dp(1f)), palette.stroke)
                }
                setOnClickListener {
                    onMode(i)
                    paint()
                }
            }
            views.add(chip)
            chips.addView(chip, LinearLayout.LayoutParams(
                0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f
            ).apply { marginStart = if (i == 0) 0 else dp(6f) })
        }
        wrap.addView(chips, LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT
        ))
        paint()
        return wrap
    }

    /** The grip the reader drags, and the small translucent target that also opens the panel. */
    private fun handle(): View = View(context).apply {
        background = GradientDrawable().apply {
            cornerRadius = dp(3f).toFloat()
            setColor(palette.muted)
        }
        alpha = 0.55f
        layoutParams = LinearLayout.LayoutParams(dp(44f), dp(4f)).apply {
            gravity = Gravity.CENTER_HORIZONTAL
            bottomMargin = dp(14f)
        }
        contentDescription = context.getString(R.string.panel_handle)
        setOnClickListener { onHandle() }
    }

    /** The panel's name at the start of the row and the X that closes it at the end. */
    private fun header(): View = LinearLayout(context).apply {
        orientation = LinearLayout.HORIZONTAL
        gravity = Gravity.CENTER_VERTICAL
        setPadding(0, 0, 0, dp(12f))
        addView(TextView(context).apply {
            // نفس عنوان درج قارئ الصور بالحرف — تطابق كامل بين القارئين، ومن resources
            // عشان يتغير مع لغة التطبيق (طلب محمد ٢٨ ديسمبر)
            text = context.getString(R.string.panel_mushaf)
            textSize = 18f
            setTextColor(palette.text)
            typeface = Fonts.bold(context)
        }, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        addView(close())
    }

    private fun close(): View = TextView(context).apply {
        text = "\u2715"
        textSize = 17f
        setTextColor(palette.muted)
        gravity = Gravity.CENTER
        isClickable = true
        isFocusable = true
        contentDescription = context.getString(R.string.close)
        setOnClickListener { onHandle() }
        layoutParams = LinearLayout.LayoutParams(dp(40f), dp(40f))
    }

    /** صف كامل العرض: أيقونة ذهبية، عنوان، سهم — زي درج قارئ الصور. */
    private fun rowItem(index: Int): View {
        val icons = intArrayOf(
            Symbols.MENU_BOOK, Symbols.ABC, Symbols.INFO, Symbols.HEADPHONES,
            Symbols.BOOKMARK, Symbols.TUNE, Symbols.CALENDAR_MONTH
        )
        // نفس أسماء صفوف درج قارئ الصور بالحرف — القارئان بيتكلموا بنفس اللغة
        // من resources مش نصوص مكتوبة في الكود — عشان تتغير مع لغة التطبيق
        val titles = arrayOf(
            context.getString(R.string.panel_mushaf),
            context.getString(R.string.panel_search_verses),
            context.getString(R.string.panel_index),
            context.getString(R.string.panel_choose_reciter),
            context.getString(R.string.panel_marks),
            context.getString(R.string.panel_autoscroll),
            context.getString(R.string.panel_repeat_ayah)
        )
        // توحيد الشكل (قرار محمد): كل صف — ما عدا صف القارئ اللي له قائمة منسدلة جوه الدرج —
        // بيتبني من نفس المكوّن اللي درج قارئ الصور بيستخدمه، فالشكل واحد في الوضعين
        // وأي تعديل بيتم في `ReaderMenu` مرة واحدة.
        if (index != CELL_RECITER) {
            val icons2 = intArrayOf(
                R.drawable.ic_m_menu_book, R.drawable.ic_m_search, R.drawable.ic_nav_index,
                R.drawable.ic_m_menu_book, R.drawable.ds_bookmark, R.drawable.ic_m_speed,
                R.drawable.ic_m_repeat
            )
            // في وضع الصور الصف معناه «افتح المكتوب» — الاسم بيقول ده بدل «المصحف» المبهمة.
            val label = if (index == CELL_MUSHAF && imageMode) context.getString(R.string.mushaf_mode_text)
            else titles[index]
            return ReaderMenu.row(
                context as android.app.Activity, palette,
                ReaderMenu.Item(
                    label = label,
                    value = cellValue(index),
                    iconRes = icons2[index],
                    chevron = true,
                    onTap = { onCell(index) }
                )
            )
        }
        val wrap = LinearLayout(context).apply { orientation = LinearLayout.VERTICAL }
        // توجيه محمد (١ يناير): نفس مقاسات ReaderMenu.row بالحرف (حشو ١٥/١٦، شارة أيقونة
        // دائرية ٢٠dp، عنوان ١٤٫٥) عشان صف «اختيار القارئ» مايبانش مختلف عن باقي الصفوف
        // في المكتوب والمصور.
        val line = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(15f), dp(16f), dp(15f), dp(16f))
            isClickable = true
            isFocusable = true
            setOnClickListener { onCell(index) }
        }
        val badge = android.widget.FrameLayout(context).apply {
            background = GradientDrawable().apply {
                shape = GradientDrawable.OVAL
                setColor((palette.gold and 0x00FFFFFF) or 0x1F000000)
            }
        }
        badge.addView(android.widget.ImageView(context).apply {
            setImageResource(R.drawable.ic_reader_listen)
            setColorFilter(palette.gold)
        }, android.widget.FrameLayout.LayoutParams(dp(12f), dp(12f), Gravity.CENTER))
        line.addView(badge, LinearLayout.LayoutParams(dp(20f), dp(20f)).apply { marginEnd = dp(10f) })
        val reciterRow = index == CELL_RECITER
        // «اختيار القارئ» بيعرض اسم القارئ الحالي، وسطرين لو الاسم طويل — ممنوع يتقصّ
        val titleView = android.widget.TextView(context).apply {
            text = if (reciterRow) titles[index] + " · " + currentReciter() else titles[index]
            textSize = 14.5f
            setTextColor(palette.text)
            gravity = Gravity.START or Gravity.CENTER_VERTICAL
            maxLines = if (reciterRow) 2 else 1
            ellipsize = null
            setPadding(dp(10f), 0, 0, 0)
        }
        line.addView(titleView, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
        val chevronView = android.widget.TextView(context).apply {
            text = if (reciterRow) "\u25BE" else "‹"
            textSize = 16f
            setTextColor(palette.muted)
        }
        line.addView(chevronView)
        wrap.addView(line, LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT
        ))
        wrap.addView(View(context).apply { setBackgroundColor(palette.divider) },
            LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, Math.max(1, dp(0.6f))).apply {
                marginStart = dp(32f)
            })
        if (reciterRow) {
            // قائمة منسدلة جوه الدرج: مستطيل بنفس عرض السطر، تحته — مش شيت ولا صفحة جوه صفحة
            val list = LinearLayout(context).apply {
                orientation = LinearLayout.VERTICAL
                background = GradientDrawable().apply {
                    cornerRadius = dp(12f).toFloat()
                    setColor(palette.card)
                    setStroke(Math.max(1, dp(1f)), palette.stroke)
                }
                setPadding(dp(6f), dp(4f), dp(6f), dp(6f))
            }
            // القائمة الطويلة بتتمرّر جوه نفس المستطيل — الصفوف السبعة بتفضل كلها ظاهرة
            val scroller = android.widget.ScrollView(context).apply {
                isFillViewport = false
                addView(list, LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT))
            }
            // القائمة مقفولة في الأصل: مفيش مساحة محجوزة وهي مقفولة
            scroller.visibility = View.GONE
            fun fill() {
                list.removeAllViews()
                reciters().forEach { r ->
                    val picked = r.code == currentReciter() || r.arabic == currentReciter()
                    list.addView(TextView(context).apply {
                        text = (if (picked) "\u2713  " else "") + com.gprayer.app.core.QuranAudio.displayName(context, r)
                        textSize = 14f
                        setTextColor(if (picked) palette.gold else palette.text)
                        gravity = Gravity.START or Gravity.CENTER_VERTICAL
                        setPadding(dp(12f), dp(11f), dp(12f), dp(11f))
                        isClickable = true
                        Fonts.body(this, context, picked)
                        setOnClickListener {
                            onReciterPicked(r.code)
                            scroller.visibility = View.GONE
                            chevronView.text = "\u25BE"
                            titleView.text = titles[CELL_RECITER] + " · " + currentReciter()
                        }
                    }, LinearLayout.LayoutParams(
                        LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT))
                }
            }
            line.setOnClickListener {
                if (scroller.visibility == View.VISIBLE) {
                    scroller.visibility = View.GONE
                    chevronView.text = "\u25BE"
                } else {
                    fill()
                    scroller.visibility = View.VISIBLE
                    chevronView.text = "\u25B4"
                }
            }
            collapseReciters = {
                if (scroller.visibility == View.VISIBLE) {
                    scroller.visibility = View.GONE
                    chevronView.text = "\u25BE"
                }
            }
            wrap.addView(scroller, LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, dp(210f)).apply {
                marginStart = dp(6f); marginEnd = dp(6f); bottomMargin = dp(6f)
            })
        }
        return wrap
    }

    /** The whole panel as a child of the page, so the caller only has to add and animate it. */
    fun attach(parent: ViewGroup): View {
        val view = build()
        // الدرج بيطلع من الجنب (طلب محمد): عرض 260dp من ناحية النهاية، بكامل الارتفاع
        val lp = android.widget.FrameLayout.LayoutParams(
            dp(260f), ViewGroup.LayoutParams.MATCH_PARENT
        ).apply { gravity = Gravity.START }
        view.elevation = dp(12f).toFloat()
        parent.addView(view, lp)
        return view
    }
}
