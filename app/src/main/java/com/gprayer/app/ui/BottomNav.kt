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

    // طقم الأيقونات الموحّد: ٢٤dp · سماكة ٢ · نفس الشبكة في كل التطبيق
    private val icons = intArrayOf(
        R.drawable.ds_prayer_times,
        R.drawable.ds_quran,
        R.drawable.ds_library,
        R.drawable.ds_settings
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
        is QuranActivity, is QuranReaderActivity, is QuranSearchActivity -> QURAN
        is LibraryActivity -> LIBRARY
        // شاشات جوّه المكتبة (المسبحة، الراديو، الأذكار…) بتتقفل من «المواقيت»،
        // فالمواقيت هي النشطة عليها. بار كله رمادي بيبقى للحالات المودالية بس.
        is HadithChapterActivity,
        is HadithSearchActivity, is AdhkarChapterActivity, is SunnahActivity,
        is NamesActivity, is DuasActivity, is TasbihActivity,
        is RadioActivity, is QiblaActivity, is MonthActivity,
        is HijriActivity, is ZakatActivity, is KhatmaActivity, is ReadingLogActivity,
        is AlarmsActivity -> PRAYER
        is SettingsActivity -> SETTINGS
        else -> -1
    }

    fun attach(activity: Activity, current: Int) {
        val host = activity.findViewById<LinearLayout>(R.id.bottomNavHost) ?: return
        host.removeAllViews()
        // شريط واحد في كل الشاشات: نفس الـ٤ تابات ونفس الترتيب ونفس اللون (النشط خمري).
        // الشاشة اللي مش من الأربعة بتظهر والمواقيت هي النشطة، زي ما الشريط في الرئيسية.
        // الشاشات اللي مش من الأربعة الأساسية مالهاش تاب ملوّن: تلوين تاب مش بتاعها
        // (زي ما كان الراديو بيلوّن «المكتبة») بيلخبط المستخدم
        val index = current
        val tabs = com.gprayer.app.ui.views.BottomTabsView(activity)
        tabs.layoutParams = LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.MATCH_PARENT
        )
        host.addView(tabs)
        tabs.show(index)
    }

    /** Small helper so list rows can tint themselves the same way. */
    fun typeface(activity: Activity, bold: Boolean): Typeface =
        if (bold) Fonts.bold(activity) else Fonts.regular(activity)
}
