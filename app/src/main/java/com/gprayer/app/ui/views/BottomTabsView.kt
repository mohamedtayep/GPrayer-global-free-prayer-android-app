package com.gprayer.app.ui.views

import android.content.Context
import android.content.Intent
import android.graphics.Typeface
import android.util.AttributeSet
import android.view.Gravity
import android.view.View
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import androidx.core.content.res.ResourcesCompat
import com.gprayer.app.R
import com.gprayer.app.core.Palette
import com.gprayer.app.ui.BottomNav

/**
 * SPEC: design v19 — the fixed bottom bar with the four destinations: المواقيت · القرآن ·
 * المكتبة · الضبط. 64dp tall, 1dp top rule, icon 24 and label 11, the current one in copper.
 * It never scrolls and it never moves.
 */
class BottomTabsView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null,
    defStyle: Int = 0
) : LinearLayout(context, attrs, defStyle) {

    private val icons = intArrayOf(
        R.drawable.ic_set_clock,
        R.drawable.ic_set_mushaf,
        R.drawable.ic_set_shelf,
        R.drawable.ic_set_sliders
    )
    private val labels = intArrayOf(
        R.string.home_title,
        R.string.nav_quran,
        R.string.nav_library,
        R.string.nav_settings
    )

    private var current = BottomNav.PRAYER

    /**
     * SPEC: the user's decision (19 Dec) — on the times screen the bar's glass is painted by the
     * photo behind it, so the bar itself draws no surface. Every other screen keeps the solid bar.
     */
    fun setGlassMode(on: Boolean) {
        setBackgroundColor(if (on) android.graphics.Color.TRANSPARENT else Palette.of(context).bg)
    }

    init {
        orientation = HORIZONTAL
        gravity = Gravity.CENTER_VERTICAL
        setBackgroundColor(Palette.of(context).bg)
        show(BottomNav.PRAYER)
    }

    fun show(index: Int) {
        current = index
        removeAllViews()
        val palette = Palette.of(context)
        val density = resources.displayMetrics.density
        // 1dp top rule, drawn as a hairline child so the bar keeps its own height.
        for (i in icons.indices) {
            val active = i == current
            val item = LinearLayout(context).apply {
                orientation = VERTICAL
                gravity = Gravity.CENTER
                layoutParams = LayoutParams(0, LayoutParams.MATCH_PARENT, 1f)
                isClickable = true
                setOnClickListener {
                    if (i == current) return@setOnClickListener
                    val activity = (context as? android.app.Activity)
                    val intent = if (activity != null) BottomNav.intent(activity, i)
                    else Intent(context, BottomNav.target(i))
                    context.startActivity(
                        intent.addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP)
                    )
                }
            }
            val icon = ImageView(context).apply {
                layoutParams = LayoutParams((24 * density).toInt(), (24 * density).toInt())
                setImageResource(icons[i])
                setColorFilter(if (active) palette.gold else palette.muted)
            }
            val label = TextView(context).apply {
                text = context.getString(labels[i])
                textSize = 11f
                setTextColor(if (active) palette.gold else palette.muted)
                typeface = com.gprayer.app.core.Fonts.regular(context)
                layoutParams = LayoutParams(LayoutParams.WRAP_CONTENT, LayoutParams.WRAP_CONTENT).apply {
                    topMargin = (3 * density).toInt()
                }
            }
            item.addView(icon)
            item.addView(label)
            addView(item)
        }
    }

    override fun onAttachedToWindow() {
        super.onAttachedToWindow()
        visibility = View.VISIBLE
    }
}
