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
    private val onHandle: () -> Unit = {}
) {

    companion object {
        // الترجمة اتشالت: مفيش خلية ليها، والفهارس اللي بعدها نزلت واحد.
        const val CELL_TAFSIR = 0
        const val CELL_WORDS = 1
        const val CELL_ASBAB = 2
        const val CELL_TAJWEED = 3
        const val CELL_LISTEN = 4
        const val CELL_MARKS = 5
        const val CELL_SETTINGS = 6
        const val CELL_HIFZ = 7
        const val CELL_KHATMA = 8
        const val CELL_IRAB = 9
        const val CELL_BALAGHA = 10
        const val CELL_MUSHAF = 11
        const val COUNT = 12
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
        panel.addView(row(cells(0)))
        panel.addView(row(cells(1)).apply {
            (layoutParams as? LinearLayout.LayoutParams)?.topMargin = dp(8f)
        })
        panel.addOnLayoutChangeListener { _, _, _, _, _, _, _, _, _ -> fitNames(panel) }
        return panel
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
            text = context.getString(R.string.panel_title)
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

    private fun row(cells: List<View>): LinearLayout = LinearLayout(context).apply {
        tag = "cells"
        orientation = LinearLayout.HORIZONTAL
        cells.forEachIndexed { index, cell ->
            addView(cell, LinearLayout.LayoutParams(0, dp(104f), 1f).apply {
                if (index < cells.lastIndex) marginEnd = dp(8f)
            })
        }
    }

    private fun cells(half: Int): List<View> {
        // Material Symbols codepoints: the approved icon set, drawn from the bundled face.
        // "settings" (E8B8) is not in the subset, so the reading settings cell uses "tune" (E429).
        val icons = intArrayOf(
            Symbols.MENU_BOOK, Symbols.ABC, Symbols.INFO, Symbols.PALETTE,
            Symbols.HEADPHONES, Symbols.BOOKMARK, Symbols.TUNE, Symbols.SCHOOL, Symbols.CALENDAR_MONTH
        )
        val titles = intArrayOf(
            R.string.panel_tafsir,
            R.string.panel_words, R.string.panel_asbab,
            R.string.panel_tajweed, R.string.panel_listen,
            R.string.panel_marks, R.string.panel_settings,
            R.string.panel_hifz, R.string.panel_khatma
        )
        // الإعراب والبلاغة: أيقوناتهما من رسم التطبيق نفسه (الخط المحزوم فيه ١٤ رمز بس،
        // فرسم جديد كان هيطلع مربع فاضي). باقي الخلايا زي ما هي.
        val drawables = intArrayOf(
            0, 0, 0, 0, 0, 0, 0, 0, 0,
            R.drawable.ic_tool_book, R.drawable.ic_tool_book_leaf, R.drawable.ic_m_menu_book
        )
        // الإعراب والبلاغة والمصحف: خلايا بأيقونات من رسم التطبيق نفسه (الخط المحزوم ١٤ رمز بس).
        val extraTitles = intArrayOf(
            R.string.balloon_irab, R.string.balloon_balagha, R.string.drawer_mushaf
        )
        val total = titles.size + extraTitles.size
        val start = half * 6
        val count = (total - start).coerceIn(0, 6)
        return (0 until count).map { i ->
            val index = start + i
            val title = if (index < titles.size) titles[index] else extraTitles[index - titles.size]
            if (drawables[index] != 0) {
                cellDrawable(drawables[index], title) { onCell(index) }
            } else {
                cell(icons[index], title) { onCell(index) }
            }
        }
    }

    /** خلية بأيقونة رسم عادية (مش رمز من خط الأيقونات) — نفس مقاس وشكل باقي الخلايا. */
    private fun cellDrawable(res: Int, title: Int, onClick: () -> Unit): View {
        val cell = cellShell(onClick)
        cell.addView(android.widget.ImageView(context).apply {
            setImageResource(res)
            setColorFilter(palette.gold)
            contentDescription = context.getString(title)
        }, LinearLayout.LayoutParams(dp(24f), dp(24f)))
        cell.addView(nameView(title))
        return cell
    }

    private fun cell(icon: Int, title: Int, onClick: () -> Unit): View {
        val cell = cellShell(onClick)
        cell.addView(TextView(context).apply {
            text = String(Character.toChars(icon))
            typeface = Fonts.symbols(context)
            textSize = 24f
            setTextColor(palette.gold)
            gravity = Gravity.CENTER
        }, LinearLayout.LayoutParams(dp(28f), dp(28f)))
        cell.addView(nameView(title))
        return cell
    }

    /** الهيكل المشترك للخلية: خلفية، إطار، ولمسة. */
    private fun cellShell(onClick: () -> Unit): LinearLayout = LinearLayout(context).apply {
        orientation = LinearLayout.VERTICAL
        gravity = Gravity.CENTER
        setPadding(dp(8f), dp(12f), dp(8f), dp(12f))
        background = GradientDrawable().apply {
            cornerRadius = dp(18f).toFloat()
            setColor(palette.bgDeep)
            setStroke(dp(1f), palette.stroke)
        }
        isClickable = true
        isFocusable = true
        setOnClickListener { onClick() }
    }

    /** اسم الخلية تحت أيقونتها. */
    private fun nameView(title: Int): TextView = TextView(context).apply {
            text = context.getString(title)
            textSize = 11.5f
            setTextColor(palette.text)
            gravity = Gravity.CENTER
            maxLines = 2
            setPadding(0, dp(8f), 0, 0)
            Fonts.body(this, context)
            // SPEC: a name never breaks inside a word. Lines break between words only, and the
            // size comes down until the widest word fits its cell (see fitNames).
            breakStrategy = android.text.Layout.BREAK_STRATEGY_SIMPLE
            hyphenationFrequency = android.text.Layout.HYPHENATION_FREQUENCY_NONE
        }

    /**
     * Narrow phones and large system fonts squeeze a name below the width of its longest word,
     * and Android then breaks the word itself ("التفسي / ر"). This brings the size down until
     * the longest word fits, so the line can only break where a space is.
     */
    internal fun fitNames(panel: View) {
        val rows = (panel as? ViewGroup)?.let { root ->
            (0 until root.childCount).mapNotNull { root.getChildAt(it) as? ViewGroup }
                .filter { it.tag == "cells" }
        } ?: return
        for (row in rows) {
            for (i in 0 until row.childCount) {
                val cell = row.getChildAt(i) as? ViewGroup ?: continue
                val name = cell.getChildAt(1) as? TextView ?: continue
                val inner = cell.width - cell.paddingStart - cell.paddingEnd
                if (inner <= 0) continue
                var guard = 0
                while (guard++ < 40) {
                    val widest = name.text.split(' ').maxOfOrNull { name.paint.measureText(it) } ?: 0f
                    if (widest <= inner) break
                    name.setTextSize(android.util.TypedValue.COMPLEX_UNIT_PX, name.textSize * 0.94f)
                }
            }
        }
    }

    /** The whole panel as a child of the page, so the caller only has to add and animate it. */
    fun attach(parent: ViewGroup): View {
        val view = build()
        // the sheet sits at the foot of the page, over it, and rises from there
        val lp = android.widget.FrameLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT
        ).apply { gravity = Gravity.BOTTOM }
        view.elevation = dp(12f).toFloat()
        parent.addView(view, lp)
        return view
    }
}
