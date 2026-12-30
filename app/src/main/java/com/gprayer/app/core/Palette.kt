package com.gprayer.app.core

import android.content.Context
import android.view.ContextThemeWrapper
import androidx.annotation.ColorInt
import com.gprayer.app.R

/**
 * The visual identity in one place. Canvas drawing (widget, progress ring, compass)
 * reads colours from here so the bitmap surfaces and the XML screens stay in step.
 */
class Palette(
    @ColorInt val bg: Int,
    @ColorInt val bgDeep: Int,
    @ColorInt val card: Int,
    @ColorInt val stroke: Int,
    @ColorInt val text: Int,
    @ColorInt val muted: Int,
    @ColorInt val accent: Int,
    @ColorInt val gold: Int,
    @ColorInt val divider: Int,
    @ColorInt val highlight: Int,
    val night: Boolean,
    val theme: AppTheme = AppTheme.DARK
) {
    companion object {
        private val ATTRS = intArrayOf(
            R.attr.mwBg, R.attr.mwBgDeep, R.attr.mwCard, R.attr.mwCardStroke,
            R.attr.mwText, R.attr.mwTextMuted, R.attr.mwAccent, R.attr.mwGold,
            R.attr.mwDivider, R.attr.mwHighlight
        )

        // المؤشرات هنا ترتيب `ATTRS` أعلاه بالحرف، وlint مابيقدرش يتبعها لأن المصفوفة
        // مبنية وقت التشغيل — الكشف ده مقصود ومتحقَّق منه في PaletteTest.
        @android.annotation.SuppressLint("ResourceType")
        fun of(context: Context, theme: AppTheme): Palette {
            val themed = ContextThemeWrapper(context, theme.styleRes)
            val a = themed.obtainStyledAttributes(ATTRS)
            try {
                return Palette(
                    bg = a.getColor(0, 0xFF071A20.toInt()),
                    bgDeep = a.getColor(1, 0xFF0C242C.toInt()),
                    card = a.getColor(2, 0xFF0C242C.toInt()),
                    stroke = a.getColor(3, 0xFF1C3A44.toInt()),
                    text = a.getColor(4, 0xFFF6EFE1.toInt()),
                    muted = a.getColor(5, 0xFF8AA5AC.toInt()),
                    accent = a.getColor(6, 0xFF5CA3AC.toInt()),
                    gold = a.getColor(7, 0xFFE0BC77.toInt()),
                    divider = a.getColor(8, 0xFF1C3A44.toInt()),
                    highlight = a.getColor(9, 0xFF132F39.toInt()),
                    night = theme.night,
                    theme = theme
                )
            } finally {
                a.recycle()
            }
        }

        fun of(context: Context, night: Boolean): Palette =
            of(context, if (night) AppTheme.DARK else AppTheme.WHITE)

        fun of(context: Context): Palette = of(context, Prefs.theme)
    }
}
