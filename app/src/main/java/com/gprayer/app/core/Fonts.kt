package com.gprayer.app.core

import android.content.Context
import android.graphics.Typeface
import android.widget.TextView
import androidx.core.content.res.ResourcesCompat
import com.gprayer.app.R

/**
 * Tajawal for the interface, Amiri for display lines. Both are SIL OFL 1.1.
 * The royal theme uses Amiri for body text too, which is what changes the feel
 * of the whole app when the user picks it.
 */
object Fonts {
    private var regular: Typeface? = null
    private var bold: Typeface? = null
    private var displayRegular: Typeface? = null
    private var displayBold: Typeface? = null
    private var scriptRegular: Typeface? = null
    private var scriptBold: Typeface? = null

    /**
     * Urdu writes letters Tajawal and Amiri do not carry (ٹ ڈ ڑ ں ے ھ). The device's own face
     * draws them, so the whole interface switches rather than mixing two fonts on one line.
     * Not cached: the reader can change language without restarting the app.
     */
    private fun urduScript(): Boolean = LocaleHelper.tag() == "ur"

    fun regular(context: Context): Typeface {
        if (urduScript()) return Typeface.create("sans-serif", Typeface.NORMAL)
        if (Prefs.theme.amiriBody) return displayLight(context)
        regular?.let { return it }
        val tf = ResourcesCompat.getFont(context, R.font.tajawal_regular) ?: Typeface.DEFAULT
        regular = tf
        return tf
    }

    fun bold(context: Context): Typeface {
        if (urduScript()) return Typeface.create("sans-serif", Typeface.BOLD)
        if (Prefs.theme.amiriBody) return display(context)
        bold?.let { return it }
        val tf = ResourcesCompat.getFont(context, R.font.tajawal_bold) ?: Typeface.DEFAULT_BOLD
        bold = tf
        return tf
    }

    fun display(context: Context): Typeface {
        if (urduScript()) return Typeface.create("sans-serif-medium", Typeface.NORMAL)
        displayBold?.let { return it }
        val tf = ResourcesCompat.getFont(context, R.font.amiri_bold) ?: Typeface.DEFAULT_BOLD
        displayBold = tf
        return tf
    }

    fun displayLight(context: Context): Typeface {
        displayRegular?.let { return it }
        val tf = ResourcesCompat.getFont(context, R.font.amiri_regular) ?: Typeface.DEFAULT
        displayRegular = tf
        return tf
    }

    /**
     * For fully vocalised religious text: Quran, hadith, tafsir, adhkar.
     * Scheherazade New is drawn for complete tashkeel, so the marks sit on their
     * letters instead of colliding with the line above.
     */
    /**
     * SPEC: reader v19 — the mushaf page follows the reader's font choice.
     */
    /** SPEC: one riwaya ships - Hafs - so the mushaf always uses its own face. */
    fun mushaf(context: Context): Typeface =
        if (Prefs.quranFontFamily == "amiri") displayLight(context) else script(context)


    fun script(context: Context): Typeface {
        scriptRegular?.let { return it }
        val tf = ResourcesCompat.getFont(context, R.font.scheherazade_regular) ?: displayLight(context)
        scriptRegular = tf
        return tf
    }

    fun scriptBold(context: Context): Typeface {
        scriptBold?.let { return it }
        val tf = ResourcesCompat.getFont(context, R.font.scheherazade_bold) ?: display(context)
        scriptBold = tf
        return tf
    }

    fun body(view: TextView, context: Context, isBold: Boolean = false) {
        view.typeface = if (isBold) bold(context) else regular(context)
    }

    fun headline(view: TextView, context: Context) {
        view.typeface = display(context)
    }
}
