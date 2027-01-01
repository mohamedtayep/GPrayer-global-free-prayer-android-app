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

    // ---- درجات السطح (بند ٥): أربع درجات بس، من الأرضية للمرتفع ------------------
    /** ١ الأرضية · ٢ الكارت · ٣ المرتفع (شيت/ديالوج) · ٤ أعمق (شريط سفلي) */
    val surface1: Int get() = bg
    val surface2: Int get() = card
    // بند ٥ (3.0.0): نفس القاعدة في الوضعين — السطح المرتفع درجة أغمق من الكارت، والأعمق
    // درجتين. القاعدة واحدة، فالوضع الليلي والنهاري بيمشوا على نفس السلّم بدل ما كل واحد
    // ياخد لون مختلف (النهاري كان بياخد «highlight» الوردي، وده كان بيكسر التدرّج).
    val surface3: Int get() = if (night) mix(card, text, 0.07f) else mix(card, text, 0.045f)
    val surface4: Int get() = if (night) mix(card, text, 0.12f) else mix(card, text, 0.085f)

    // ---- لون واحد لكل معنى (بند ٤) ----------------------------------------------
    /** الفعل المهم (زرار أساسي، اختيار حالي) */
    val meaningAction: Int get() = accent
    /** نجاح/تم */
    val meaningGood: Int get() = if (night) 0xFF6FBF8B.toInt() else 0xFF2E7D52.toInt()
    /** تحذير (مش خطر) */
    val meaningWarn: Int get() = if (night) 0xFFE4A96B.toInt() else 0xFF8A5A1E.toInt()
    /** خطر أو حذف */
    val meaningBad: Int get() = if (night) 0xFFE4796B.toInt() else 0xFFB3402F.toInt()

    private fun mix(from: Int, to: Int, amount: Float): Int {
        fun channel(shift: Int): Int {
            val a = (from shr shift) and 0xFF
            val b = (to shr shift) and 0xFF
            return (a + (b - a) * amount).toInt().coerceIn(0, 255)
        }
        return (0xFF shl 24) or (channel(16) shl 16) or (channel(8) shl 8) or channel(0)
    }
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
