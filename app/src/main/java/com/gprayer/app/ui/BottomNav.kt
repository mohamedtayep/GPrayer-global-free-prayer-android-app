package com.gprayer.app.ui

import android.app.Activity
import android.content.Intent
import android.graphics.Typeface
import android.view.Gravity
import android.view.View
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import com.gprayer.app.R
import com.gprayer.app.core.Fonts
import com.gprayer.app.core.Palette

/**
 * The fixed bar at the bottom of the main screens. It never scrolls: the four
 * destinations stay under the thumb on every screen.
 */
object BottomNav {

    const val PRAYER = 0
    const val QURAN = 1
    const val LIBRARY = 2
    const val SETTINGS = 3

    private val icons = intArrayOf(
        R.drawable.ic_nav_prayer,
        R.drawable.ic_nav_quran,
        R.drawable.ic_nav_library,
        R.drawable.ic_settings
    )

    private val labels = intArrayOf(
        R.string.nav_prayer,
        R.string.nav_quran,
        R.string.nav_library,
        R.string.nav_settings
    )

    fun target(index: Int): Class<*> = when (index) {
        QURAN -> QuranActivity::class.java
        LIBRARY -> LibraryActivity::class.java
        SETTINGS -> SettingsActivity::class.java
        else -> MainActivity::class.java
    }

    /** Which of the four destinations a screen belongs to, or -1 for a screen that is none of them. */
    fun indexFor(activity: Activity): Int = when (activity) {
        is MainActivity -> PRAYER
        is QuranActivity, is QuranReaderActivity, is QuranIndexActivity, is QuranSearchActivity -> QURAN
        is LibraryActivity, is TafsirBookActivity, is HadithChapterActivity,
        is HadithSearchActivity, is AdhkarChapterActivity, is SunnahActivity,
        is BookmarksActivity, is NamesActivity, is DuasActivity, is TasbihActivity,
        is RadioActivity, is IqamaActivity, is QiblaActivity, is MonthActivity,
        is HijriActivity, is ZakatActivity, is KhatmaActivity, is ReadingLogActivity,
        is AlarmsActivity -> LIBRARY
        is SettingsActivity, is RateActivity -> SETTINGS
        else -> -1
    }

    fun attach(activity: Activity, current: Int) {
        val host = activity.findViewById<LinearLayout>(R.id.bottomNavHost) ?: return
        host.removeAllViews()
        val palette = Palette.of(activity)
        val density = activity.resources.displayMetrics.density
        for (index in 0 until 4) {
            val item = LinearLayout(activity)
            item.orientation = LinearLayout.VERTICAL
            item.gravity = Gravity.CENTER
            item.layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.MATCH_PARENT, 1f)

            val active = index == current
            val tint = if (active) palette.gold else palette.muted

            val icon = ImageView(activity)
            val size = (22 * density).toInt()
            icon.layoutParams = LinearLayout.LayoutParams(size, size)
            icon.setImageResource(icons[index])
            icon.setColorFilter(tint)
            item.addView(icon)

            val label = TextView(activity)
            label.text = activity.getString(labels[index])
            label.textSize = 11f
            label.setTextColor(tint)
            label.gravity = Gravity.CENTER
            label.typeface = if (active) Fonts.bold(activity) else Fonts.regular(activity)
            label.layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply { topMargin = (3 * density).toInt() }
            item.addView(label)

            item.setOnClickListener {
                if (index == current) return@setOnClickListener
                activity.startActivity(
                    Intent(activity, target(index)).addFlags(
                        Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP
                    )
                )
            }
            host.addView(item)
        }
    }

    /** Small helper so list rows can tint themselves the same way. */
    fun typeface(activity: Activity, bold: Boolean): Typeface =
        if (bold) Fonts.bold(activity) else Fonts.regular(activity)
}
