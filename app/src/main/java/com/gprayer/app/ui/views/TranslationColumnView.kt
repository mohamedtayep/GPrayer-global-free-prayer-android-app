package com.gprayer.app.ui.views

import android.content.Context
import android.util.AttributeSet
import android.util.TypedValue
import android.view.Gravity
import android.view.View
import android.widget.LinearLayout
import android.widget.TextView
import com.gprayer.app.core.Fonts
import com.gprayer.app.core.Palette
import com.gprayer.app.core.QuranDisplay
import com.gprayer.app.core.QuranPages
import com.gprayer.app.core.TranslationRepository

/**
 * SPEC: the user's decision (20 Dec) - when the printed page is an image and a translation is on,
 * the translation is a column under the page, never laid over it. This is that column: the verses
 * of one page, each in its own language and its own direction, in the order the page reads them.
 *
 * It never borrows another language's words: a verse whose language has no text is simply absent.
 */
class TranslationColumnView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null
) : LinearLayout(context, attrs) {

    var onAyahClick: ((surah: Int, ayah: Int) -> Unit)? = null

    init {
        orientation = VERTICAL
    }

    fun setPage(context: Context, page: Int, palette: Palette) {
        removeAllViews()
        val info = TranslationRepository.current(context) ?: return
        val range = QuranPages.rangeOf(context, page) ?: return
        val ink = if (palette.night) 0xFFF1E6CE.toInt() else 0xFF2B2118.toInt()
        val first = range.first
        val last = range.second
        for (surah in first.first..last.first) {
            val verses = try {
                QuranDisplay.surah(context, surah)
            } catch (e: Exception) {
                emptyList()
            }
            if (verses.isEmpty()) continue
            val from = if (surah == first.first) first.second else 1
            val to = if (surah == last.first) last.second.coerceAtMost(verses.size) else verses.size
            if (from > to) continue
            for (ayah in from..to) {
                val words = TranslationRepository.ayah(context, surah, ayah)
                if (words.isBlank()) continue
                addView(TextView(context).apply {
                    text = words
                    setTextSize(TypedValue.COMPLEX_UNIT_SP, 16f)
                    setTextColor((ink and 0x00FFFFFF) or 0xE6000000.toInt())
                    textDirection = if (info.isRtl) View.TEXT_DIRECTION_RTL else View.TEXT_DIRECTION_LTR
                    gravity = if (info.isRtl) Gravity.END else Gravity.START
                    setLineSpacing(dp(4f), 1.35f)
                    setPadding(dp(18f).toInt(), dp(10f).toInt(), dp(18f).toInt(), dp(10f).toInt())
                    Fonts.body(this, context)
                    isClickable = true
                    setOnClickListener { onAyahClick?.invoke(surah, ayah) }
                })
            }
        }
    }

    private fun dp(value: Float): Float = value * resources.displayMetrics.density
}
