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

    /**
     * SPEC: the user's decision (19 Dec) - the old grey scrollbar is gone from every screen. One
     * sweep after the layout covers the lists this screen builds now and the ones it adds later.
     */
    override fun onPostCreate(savedInstanceState: android.os.Bundle?) {
        super.onPostCreate(savedInstanceState)
        hideScrollbars(window.decorView)
        addBackIfMissing()
    }

    /**
     * SPEC: the user's decision (19 Dec) - every screen that opens from a library card carries a
     * way back, drawn the same way on all of them. A screen that already has its own is left alone.
     */
    private fun addBackIfMissing() {
        if (this is MainActivity || this is FirstRunActivity || this is QuranReaderActivity) return
        val root = findViewById<android.view.ViewGroup>(android.R.id.content) ?: return
        val content = root.getChildAt(0) as? android.view.ViewGroup ?: return
        if (content.findViewById<android.view.View>(R.id.btnBack) != null) return
        if (content.findViewById<android.view.View>(R.id.screenTitle) == null) return
        val button = android.widget.ImageButton(this).apply {
            setImageResource(R.drawable.ic_arrow_back)
            background = null
            setColorFilter(com.gprayer.app.core.Palette.of(this@BaseActivity).text)
            contentDescription = getString(R.string.back)
            setOnClickListener { finish() }
        }
        val side = (40 * resources.displayMetrics.density).toInt()
        val params = android.widget.FrameLayout.LayoutParams(side, side)
        params.gravity = android.view.Gravity.TOP or android.view.Gravity.START
        params.topMargin = (8 * resources.displayMetrics.density).toInt()
        params.marginStart = (8 * resources.displayMetrics.density).toInt()
        content.addView(button, params)
    }

    private fun hideScrollbars(view: android.view.View) {
        when (view) {
            is android.widget.ScrollView -> view.isVerticalScrollBarEnabled = false
            is android.widget.HorizontalScrollView -> view.isHorizontalScrollBarEnabled = false
            is android.widget.ListView -> view.isVerticalScrollBarEnabled = false
            is android.widget.GridView -> view.isVerticalScrollBarEnabled = false
            is androidx.recyclerview.widget.RecyclerView -> view.isVerticalScrollBarEnabled = false
        }
        if (view is android.view.ViewGroup) {
            for (index in 0 until view.childCount) hideScrollbars(view.getChildAt(index))
        }
    }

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
        get() = this !is MainActivity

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
                if (hasNav) BottomNav.attach(this, BottomNav.indexFor(this))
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
            if (hasNav || showsBottomNav) BottomNav.attach(this, BottomNav.indexFor(this))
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
            // SPEC: Arabic-Indic digits on every Arabic screen - a number the platform wrote
            // gets the same digits as one the app wrote. Re-checked on each layout pass so a
            // list row bound after the screen was up is covered too.
            com.gprayer.app.core.Digits.applyTo(content)
            content.viewTreeObserver.addOnGlobalLayoutListener {
                content.post { com.gprayer.app.core.Digits.applyTo(content) }
            }
        }
    }

    private fun applyFont(view: android.view.View) {
        if (view is android.widget.TextView) {
            val tf = view.typeface
            // SPEC: a screen laid out with one of the app's own faces follows the language, so a
            // phone's system font never draws a letter the app's own fonts do not carry.
            if (com.gprayer.app.core.Fonts.followsLanguage(this, tf)) {
                val bold = com.gprayer.app.core.Fonts.isBoldFace(this, tf)
                val face = if (bold) {
                    com.gprayer.app.core.Fonts.bold(this)
                } else {
                    com.gprayer.app.core.Fonts.regular(this)
                }
                view.typeface = face
                // SPEC: the Latin face reports a taller line box than Tajawal's; the box is set
                // back to the app's own height so a change of language never re-spaces a screen.
                if (com.gprayer.app.core.Fonts.isLatinFace(this, face)) {
                    view.setLineSpacing(0f, com.gprayer.app.core.Fonts.LATIN_LINE_FIX)
                }
            }
        }
        if (view is android.view.ViewGroup) {
            for (i in 0 until view.childCount) applyFont(view.getChildAt(i))
        }
    }

    private fun applyInsets(content: android.view.ViewGroup) {
        androidx.core.view.ViewCompat.setOnApplyWindowInsetsListener(content) { v, insets ->
            val bars = insets.getInsets(androidx.core.view.WindowInsetsCompat.Type.systemBars())
            v.setPadding(v.paddingLeft, v.paddingTop, v.paddingRight, bars.bottom)
            insets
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
            android.widget.LinearLayout.LayoutParams.WRAP_CONTENT
        )
        // The inset is added to this row's top padding, so a fixed height would cut the button
        // underneath it. It wraps its own content and keeps the 44dp touch target as a minimum.
        row.minimumHeight = (44 * density).toInt()
        applyTopInset(row)
        return row
    }

    /**
     * SPEC: Android 15 draws the app edge to edge, so the system's status bar is painted over the
     * top of the screen. A screen's own top row takes the bar's height as its top padding, and
     * only that row: padding the whole root would push every screen's content down whether it has
     * a top row or not.
     */
    protected fun applyTopInset(view: android.view.View) {
        // The row's own padding, read once: the bar's height is added to this number every time,
        // never to the padding a previous pass left behind. A rotation or a split screen delivers
        // the insets again, and a running total would walk the row down the screen.
        val ownTop = view.paddingTop
        androidx.core.view.ViewCompat.setOnApplyWindowInsetsListener(view) { v, insets ->
            val bars = insets.getInsets(androidx.core.view.WindowInsetsCompat.Type.systemBars())
            v.setPadding(v.paddingLeft, ownTop + bars.top, v.paddingRight, v.paddingBottom)
            insets
        }
        androidx.core.view.ViewCompat.requestApplyInsets(view)
    }

    protected fun applyPaletteToStatusBar() {
        val palette = com.gprayer.app.core.Palette.of(this)
        window.statusBarColor = palette.bg
        window.navigationBarColor = palette.bg
    }
}
