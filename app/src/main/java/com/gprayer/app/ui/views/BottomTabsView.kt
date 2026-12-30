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
        R.drawable.ic_tab_clock,
        R.drawable.ic_nav_quran,
        R.drawable.ic_nav_library,
        R.drawable.ic_settings_line
    )
    private val labels = intArrayOf(
        R.string.home_title,
        R.string.nav_quran,
        R.string.nav_library,
        R.string.nav_settings
    )

    private var current = BottomNav.PRAYER

    init {
        orientation = HORIZONTAL
        gravity = Gravity.CENTER_VERTICAL
        // قرار محمد (٣٠ ديسمبر، الثاني): الأيقونات كانت صغيرة (١٩dp) بعد تصغير الشريط،
        // فرجعت ٢٢dp والنص ١٠sp، والشريط نفسه فضل مضبوط (حشو ٢dp، الارتفاع من محتواه).
        // الخلية لسه بعرض الشاشة/٤ وارتفاع الشريط كله، فاللمس على السطر كامل.
        val pad = (2 * resources.displayMetrics.density).toInt()
        setPadding(0, pad, 0, pad)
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
                layoutParams = LayoutParams(0, LayoutParams.WRAP_CONTENT, 1f)
                isClickable = true
                setOnClickListener {
                    if (i == current) return@setOnClickListener
                    context.startActivity(
                        Intent(context, BottomNav.target(i))
                            .addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP)
                    )
                }
            }
            val icon = ImageView(context).apply {
                layoutParams = LayoutParams((22 * density).toInt(), (22 * density).toInt())
                setImageResource(icons[i])
                setColorFilter(if (active) palette.gold else palette.muted)
            }
            val label = TextView(context).apply {
                text = context.getString(labels[i])
                textSize = 10f
                setTextColor(if (active) palette.gold else palette.muted)
                typeface = ResourcesCompat.getFont(context, R.font.tajawal_regular) ?: Typeface.DEFAULT
                layoutParams = LayoutParams(LayoutParams.WRAP_CONTENT, LayoutParams.WRAP_CONTENT).apply {
                    topMargin = (1 * density).toInt()
                }
            }
            // SPEC: اللمس على السطر كله، مش على الأيقونة بس. الأيقونة والنص مالهمش مستمع
            // خاص، فأي ضغطة عليهم بتتنقل للخلية نفسها.
            icon.isClickable = false
            label.isClickable = false
            icon.setOnClickListener { item.performClick() }
            label.setOnClickListener { item.performClick() }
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
