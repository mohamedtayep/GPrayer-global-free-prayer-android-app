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
        R.drawable.ic_set_clock,
        R.drawable.ic_set_mushaf,
        R.drawable.ic_set_shelf,
        R.drawable.ic_set_sliders
    )

    private val labels = intArrayOf(
        R.string.nav_prayer,
        R.string.nav_quran,
        R.string.nav_library,
        R.string.nav_settings
    )

    /**
     * SPEC: the Quran tab is where you read, not where you pick a surah. The index is opened
     * from inside the reader, so the tab lands on the page you left.
     */
    fun target(index: Int): Class<*> = when (index) {
        QURAN -> QuranReaderActivity::class.java
        LIBRARY -> LibraryActivity::class.java
        SETTINGS -> SettingsActivity::class.java
        else -> MainActivity::class.java
    }

    /** The intent that opens a destination, with whatever that screen needs to land where it left. */
    fun intent(activity: Activity, index: Int): Intent {
        val intent = Intent(activity, target(index))
        if (index == QURAN) {
            intent.putExtra(QuranReaderActivity.EXTRA_PAGE, com.gprayer.app.core.Prefs.quranLastPage)
        }
        return intent
    }

    /** Which of the four destinations a screen belongs to, or -1 for a screen that is none of them. */
    fun indexFor(activity: Activity): Int = when (activity) {
        is MainActivity -> PRAYER
        is QuranActivity, is QuranReaderActivity, is QuranSearchActivity -> QURAN
        is LibraryActivity, is HadithChapterActivity,
        is HadithSearchActivity, is AdhkarChapterActivity, is SunnahActivity,
        is NamesActivity, is DuasActivity, is TasbihActivity,
        is RadioActivity, is IqamaActivity, is QiblaActivity, is MonthActivity,
        is HijriActivity, is ZakatActivity, is KhatmaActivity, is ReadingLogActivity,
        is AlarmsActivity -> LIBRARY
        is SettingsActivity -> SETTINGS
        else -> -1
    }

    fun attach(activity: Activity, current: Int) {
        val host = activity.findViewById<LinearLayout>(R.id.bottomNavHost) ?: return
        host.removeAllViews()
        val palette = Palette.of(activity)
        val density = activity.resources.displayMetrics.density
        // On the main screen itself there is nowhere to go back to.
        if (activity is MainActivity) {
            host.visibility = View.GONE
            return
        }
        host.visibility = View.VISIBLE
        host.gravity = Gravity.CENTER
        val button = LinearLayout(activity).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT,
                LinearLayout.LayoutParams.MATCH_PARENT
            )
            setPadding((14 * density).toInt(), 0, (14 * density).toInt(), 0)
            isClickable = true
            setOnClickListener {
                activity.startActivity(
                    Intent(activity, MainActivity::class.java)
                        .addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP)
                )
            }
        }
        val icon = ImageView(activity)
        val size = (18 * density).toInt()
        icon.layoutParams = LinearLayout.LayoutParams(size, size)
        icon.setImageResource(R.drawable.ic_home)
        icon.setColorFilter(palette.gold)
        button.addView(icon)
        val label = TextView(activity)
        label.text = activity.getString(R.string.nav_home)
        label.textSize = 11f
        label.setTextColor(palette.gold)
        label.typeface = Fonts.bold(activity)
        label.layoutParams = LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.WRAP_CONTENT,
            LinearLayout.LayoutParams.WRAP_CONTENT
        ).apply { marginStart = (5 * density).toInt() }
        button.addView(label)
        host.addView(button)
    }
    /** Small helper so list rows can tint themselves the same way. */
    fun typeface(activity: Activity, bold: Boolean): Typeface =
        if (bold) Fonts.bold(activity) else Fonts.regular(activity)
}
