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
        const val CELL_TAFSIR = 0
        const val CELL_TRANSLATION = 1
        const val CELL_WORDS = 2
        const val CELL_ASBAB = 3
        const val CELL_TAJWEED = 4
        const val CELL_LISTEN = 5
        const val CELL_MARKS = 6
        const val CELL_SETTINGS = 7
        const val CELL_HIFZ = 8
        const val CELL_KHATMA = 9
        const val COUNT = 10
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
        panel.addView(title())
        panel.addView(row(cells(0)))
        panel.addView(row(cells(1)).apply {
            (layoutParams as? LinearLayout.LayoutParams)?.topMargin = dp(8f)
        })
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

    private fun title(): TextView = TextView(context).apply {
        text = context.getString(R.string.panel_title)
        textSize = 18f
        setTextColor(palette.text)
        typeface = Fonts.bold(context)
        setPadding(0, 0, 0, dp(10f))
    }

    private fun row(cells: List<View>): LinearLayout = LinearLayout(context).apply {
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
            Symbols.MENU_BOOK, Symbols.TRANSLATE, Symbols.ABC, Symbols.INFO, Symbols.PALETTE,
            Symbols.HEADPHONES, Symbols.BOOKMARK, Symbols.TUNE, Symbols.SCHOOL, Symbols.CALENDAR_MONTH
        )
        val titles = intArrayOf(
            R.string.panel_tafsir, R.string.panel_translation,
            R.string.panel_words, R.string.panel_asbab,
            R.string.panel_tajweed, R.string.panel_listen,
            R.string.panel_marks, R.string.panel_settings,
            R.string.panel_hifz, R.string.panel_khatma
        )
        val subs = intArrayOf(
            R.string.panel_tafsir_sub, R.string.panel_translation_sub,
            R.string.panel_words_sub, R.string.panel_asbab_sub,
            R.string.panel_tajweed_sub, R.string.panel_listen_sub,
            R.string.panel_marks_sub, R.string.panel_settings_sub,
            R.string.panel_hifz_sub, R.string.panel_khatma_sub
        )
        return (0 until 5).map { i ->
            val index = half * 5 + i
            cell(icons[index], titles[index], subs[index]) { onCell(index) }
        }
    }

    private fun cell(icon: Int, title: Int, sub: Int, onClick: () -> Unit): View {
        val cell = LinearLayout(context).apply {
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
        cell.addView(TextView(context).apply {
            text = String(Character.toChars(icon))
            typeface = Fonts.symbols(context)
            textSize = 22f
            setTextColor(palette.gold)
            gravity = Gravity.CENTER
        }, LinearLayout.LayoutParams(dp(24f), dp(24f)))
        cell.addView(TextView(context).apply {
            text = context.getString(title)
            textSize = 11.5f
            setTextColor(palette.text)
            gravity = Gravity.CENTER
            maxLines = 1
            setPadding(0, dp(6f), 0, 0)
            Fonts.body(this, context)
            // the cell never grows a second line: the title shrinks to stay on one, as the
            // approved design draws it
            setAutoSizeTextTypeUniformWithConfiguration(8, 12, 1, android.util.TypedValue.COMPLEX_UNIT_SP)
        })
        cell.addView(TextView(context).apply {
            text = context.getString(sub)
            textSize = 9.5f
            setTextColor(palette.muted)
            gravity = Gravity.CENTER
            maxLines = 1
            Fonts.body(this, context)
            setAutoSizeTextTypeUniformWithConfiguration(7, 10, 1, android.util.TypedValue.COMPLEX_UNIT_SP)
        })
        return cell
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
