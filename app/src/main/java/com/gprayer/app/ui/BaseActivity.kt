package com.gprayer.app.ui

import android.content.Context
import androidx.appcompat.app.AppCompatActivity
import com.gprayer.app.R
import com.gprayer.app.core.LocaleHelper
import com.gprayer.app.core.Prefs

open class BaseActivity : AppCompatActivity() {

    override fun attachBaseContext(newBase: Context) {
        Prefs.init(newBase)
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
        get() = this !is QuranReaderActivity && this !is OnboardingActivity

    override fun onCreate(savedInstanceState: android.os.Bundle?) {
        setTheme(activeTheme.styleRes)
        super.onCreate(savedInstanceState)
        if (showsBottomNav) installBottomNav()
    }

    /**
     * Puts the four-destination bar at the bottom of the screen, under whatever the
     * activity drew. Layouts that already carry the bar are left alone.
     */
    private fun installBottomNav() {
        val content = findViewById<android.view.ViewGroup>(android.R.id.content) ?: return
        content.post {
            val root = content.getChildAt(0) as? android.view.ViewGroup ?: return@post
            if (root.findViewById<android.view.View>(R.id.bottomNavHost) != null) {
                BottomNav.attach(this, BottomNav.indexFor(this))
                return@post
            }
            content.removeView(root)
            val column = android.widget.LinearLayout(this)
            column.orientation = android.widget.LinearLayout.VERTICAL
            root.layoutParams = android.widget.LinearLayout.LayoutParams(
                android.widget.LinearLayout.LayoutParams.MATCH_PARENT,
                0,
                1f
            )
            column.addView(root)
            column.addView(layoutInflater.inflate(R.layout.view_bottom_nav, column, false))
            content.addView(
                column,
                android.view.ViewGroup.LayoutParams(
                    android.view.ViewGroup.LayoutParams.MATCH_PARENT,
                    android.view.ViewGroup.LayoutParams.MATCH_PARENT
                )
            )
            BottomNav.attach(this, BottomNav.indexFor(this))
        }
    }

    protected fun applyPaletteToStatusBar() {
        val palette = com.gprayer.app.core.Palette.of(this)
        window.statusBarColor = palette.bg
        window.navigationBarColor = palette.bg
    }
}
