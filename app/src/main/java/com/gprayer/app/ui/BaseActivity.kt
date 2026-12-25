package com.gprayer.app.ui

import android.content.Context
import androidx.appcompat.app.AppCompatActivity
import com.gprayer.app.R
import com.gprayer.app.core.LocaleHelper
import com.gprayer.app.core.Prefs

open class BaseActivity : AppCompatActivity() {

    override fun attachBaseContext(newBase: Context) {
        Prefs.init(newBase)
        com.gprayer.app.core.Digits.init(newBase)
        val wrapped = LocaleHelper.wrap(newBase)
        val scale = Prefs.fontScale
        val base = if (scale != 1f) {
            val config = android.content.res.Configuration(wrapped.resources.configuration)
            config.fontScale = scale
            wrapped.createConfigurationContext(config)
        } else {
            wrapped
        }
        super.attachBaseContext(base)
    }

    /** التاب اللي الشاشة بتعلنه بنفسها، أو -1 لو الشاشة مش من الأربعة. */
    private fun declaredTab(): Int = (this as? BottomNav.Tabbed)?.tab ?: -1

    /** The theme in force: the user's pick, or day/night following the system. */
    protected open val activeTheme: com.gprayer.app.core.AppTheme
        get() {
            val chosen = Prefs.theme
            if (!Prefs.autoNight) return chosen
            val mode = resources.configuration.uiMode and android.content.res.Configuration.UI_MODE_NIGHT_MASK
            return if (mode == android.content.res.Configuration.UI_MODE_NIGHT_YES) {
                com.gprayer.app.core.AppTheme.DARK
            } else {
                com.gprayer.app.core.AppTheme.WHITE
            }
        }

    /** The mushaf reader stays page-fullscreen and onboarding has no chrome. */
    protected open val showsBottomNav: Boolean
        get() = this !is QuranReaderActivity && this !is FirstRunActivity

    /** Every screen except the main one gets its own way back, above the content. */
    protected open val showsBackArrow: Boolean
        get() = this !is MainActivity && this !is FirstRunActivity

    override fun onCreate(savedInstanceState: android.os.Bundle?) {
        setTheme(activeTheme.styleRes)
        super.onCreate(savedInstanceState)
        installChrome()
    }

    /**
     * Puts the four-destination bar at the bottom of the screen, under whatever the
     * activity drew. Layouts that already carry the bar are left alone.
     */
    private fun installChrome() {
        val content = findViewById<android.view.ViewGroup>(android.R.id.content) ?: return
        content.post {
            val root = content.getChildAt(0) as? android.view.ViewGroup ?: return@post
            // SPEC: design v19 — a screen that already carries the four-tab bar needs no second
            // bar; the pill is only for the screens that have neither.
            if (root.findViewById<android.view.View>(R.id.bottomTabs) != null) return@post
            val hasNav = root.findViewById<android.view.View>(R.id.bottomNavHost) != null
            val ownBack = root.findViewById<android.view.View>(R.id.btnBack)
            if (ownBack != null) {
                // The layout already carries its arrow; give it a proper description.
                (ownBack as? android.widget.ImageButton)?.contentDescription = getString(R.string.back)
            }
            if ((!showsBackArrow || ownBack != null) && (hasNav || !showsBottomNav)) {
                if (hasNav) BottomNav.attach(this, declaredTab())
                return@post
            }
            content.removeView(root)
            val column = android.widget.LinearLayout(this)
            column.orientation = android.widget.LinearLayout.VERTICAL
            if (showsBackArrow && ownBack == null) column.addView(backRow())
            root.layoutParams = android.widget.LinearLayout.LayoutParams(
                android.widget.LinearLayout.LayoutParams.MATCH_PARENT,
                0,
                1f
            )
            column.addView(root)
            if (showsBottomNav && !hasNav) {
                column.addView(layoutInflater.inflate(R.layout.view_bottom_nav, column, false))
            }
            content.addView(
                column,
                android.view.ViewGroup.LayoutParams(
                    android.view.ViewGroup.LayoutParams.MATCH_PARENT,
                    android.view.ViewGroup.LayoutParams.MATCH_PARENT
                )
            )
            if (hasNav || showsBottomNav) BottomNav.attach(this, declaredTab())
        }
    }

    /**
     * Every screen gets the phone's own font shapes and the system bars' space:
     * - a TextView drawn with the system typeface is switched to the bundled Arabic font, so a
     *   phone without an Arabic system font cannot break the letter joining;
     * - the content gets bottom padding the height of the system bar, so the last row of a list
     *   never ends up under the navigation buttons.
     */
    override fun onContentChanged() {
        super.onContentChanged()
        val content = findViewById<android.view.ViewGroup>(android.R.id.content) ?: return
        content.post {
            applyFont(content)
            applyInsets(content)
        }
    }

    private fun applyFont(view: android.view.View) {
        if (view is android.widget.TextView) {
            val tf = view.typeface
            val system = tf == null || tf == android.graphics.Typeface.DEFAULT || tf == android.graphics.Typeface.DEFAULT_BOLD
            if (system) {
                view.typeface = if (tf == android.graphics.Typeface.DEFAULT_BOLD) {
                    com.gprayer.app.core.Fonts.bold(this)
                } else {
                    com.gprayer.app.core.Fonts.regular(this)
                }
            }
        }
        if (view is android.view.ViewGroup) {
            for (i in 0 until view.childCount) applyFont(view.getChildAt(i))
        }
    }

    private fun dp(value: Int): Int = (value * resources.displayMetrics.density).toInt()

    private fun applyInsets(content: android.view.ViewGroup) {
        // SPEC (136): الشريط السفلي بيلزق في آخر الشاشة. قبل كده كنا بنحط مساحة شريط
        // النظام على المحتوى كله، فالشريط كان بيطلع فوق ويسيب فراغ كبير تحته.
        // دلوقتي: المحتوى من غير padding سفلي، والشريط نفسه بياخد ارتفاع + padding
        // بمقدار شريط النظام، فأيقوناته تفضل فوق الأزرار وخلفيته توصل لآخر الشاشة.
        val navHost = content.findViewById<android.view.View>(R.id.bottomNavHost)
        // الشاشات الأربعة بتحمل شريطها بنفسها (BottomTabsView، ٦٤dp) — من غير bottomNavHost.
        // قبل كده المساحة كانت بتتحط على المحتوى، فالشريط كان بيقعد فوق فراغ ميت بمقدار
        // شريط النظام. دلوقتي المساحة بتروح على الشريط نفسه زي مسار bottomNavHost بالظبط.
        val tabs = content.findViewById<android.view.View>(R.id.bottomTabs)
        val pad = { v: android.view.View, bottom: Int ->
            if (navHost != null) {
                v.setPadding(v.paddingLeft, v.paddingTop, v.paddingRight, 0)
                val lp = navHost.layoutParams
                lp.height = dp(46) + bottom
                navHost.layoutParams = lp
                navHost.setPadding(navHost.paddingLeft, navHost.paddingTop, navHost.paddingRight, bottom)
            } else if (tabs != null) {
                v.setPadding(v.paddingLeft, v.paddingTop, v.paddingRight, 0)
                val lp = tabs.layoutParams
                lp.height = dp(64) + bottom
                tabs.layoutParams = lp
                tabs.setPadding(tabs.paddingLeft, tabs.paddingTop, tabs.paddingRight, bottom)
            } else {
                // مساحة أمان صغيرة فوق شريط النظام: آخر سطر في أي قائمة مايلزقش في الحرف
                v.setPadding(v.paddingLeft, v.paddingTop, v.paddingRight, bottom + dp(8))
            }
        }
        androidx.core.view.ViewCompat.setOnApplyWindowInsetsListener(content) { v, insets ->
            val bars = insets.getInsets(androidx.core.view.WindowInsetsCompat.Type.systemBars())
            pad(v, bars.bottom)
            insets
        }
        // SPEC (121): المستمع اللي بيتسجّل بعد أول توزيع للـinsets مابيتنادىش تاني، وكان
        // المحتوى بيفضل من غير مساحة تحت فيتقص آخر سطر ورا شريط التنقل. هنا بنقرا الـinsets
        // الحالية مرة كمان بعد التخطيط.
        content.post {
            val root = androidx.core.view.ViewCompat.getRootWindowInsets(content)
            val bars = root?.getInsets(androidx.core.view.WindowInsetsCompat.Type.systemBars())
            pad(content, bars?.bottom ?: 0)
        }
        androidx.core.view.ViewCompat.requestApplyInsets(content)
    }

    /** A plain arrow above the content: the phone may have no back button at all. */
    private fun backRow(): android.view.View {
        val palette = com.gprayer.app.core.Palette.of(this)
        val density = resources.displayMetrics.density
        val row = android.widget.LinearLayout(this)
        row.orientation = android.widget.LinearLayout.HORIZONTAL
        row.gravity = android.view.Gravity.CENTER_VERTICAL
        row.setBackgroundColor(palette.bg)
        val back = android.widget.ImageButton(this)
        val size = (38 * density).toInt()
        back.layoutParams = android.widget.LinearLayout.LayoutParams(size, size)
        back.setImageResource(R.drawable.ic_arrow_back)
        back.setBackgroundResource(0)
        back.setColorFilter(palette.text)
        back.contentDescription = getString(R.string.back)
        back.setPadding((8 * density).toInt(), (8 * density).toInt(), (8 * density).toInt(), (8 * density).toInt())
        back.setOnClickListener { onBackPressedDispatcher.onBackPressed() }
        row.addView(back)
        row.layoutParams = android.widget.LinearLayout.LayoutParams(
            android.widget.LinearLayout.LayoutParams.MATCH_PARENT,
            (44 * density).toInt()
        )
        return row
    }

    protected fun applyPaletteToStatusBar() {
        val palette = com.gprayer.app.core.Palette.of(this)
        window.statusBarColor = palette.bg
        window.navigationBarColor = palette.bg
        // SPEC: لون الشريط لوحده مش كفاية — أيقوناته بتفضل بيضا على خلفية فاتحة في الوضع
        // النهاري. الوضع بيتحدد مع كل تبديل ثيم، مش مرة واحدة في الـXML.
        try {
            androidx.core.view.WindowCompat.getInsetsController(window, window.decorView)
                .isAppearanceLightStatusBars = !palette.night
            androidx.core.view.WindowCompat.getInsetsController(window, window.decorView)
                .isAppearanceLightNavigationBars = !palette.night
        } catch (e: Exception) {
            // جهاز قديم من غير دعم: اللون الغامق نفسه بيحل معظم الحالة.
        }
    }
}
