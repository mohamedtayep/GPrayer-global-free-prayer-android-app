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

    fun regular(context: Context): Typeface {
        if (Prefs.theme.amiriBody) return displayLight(context)
        regular?.let { return it }
        val tf = ResourcesCompat.getFont(context, R.font.tajawal_regular) ?: Typeface.DEFAULT
        regular = tf
        return tf
    }

    fun bold(context: Context): Typeface {
        if (Prefs.theme.amiriBody) return display(context)
        bold?.let { return it }
        val tf = ResourcesCompat.getFont(context, R.font.tajawal_bold) ?: Typeface.DEFAULT_BOLD
        bold = tf
        return tf
    }

    fun display(context: Context): Typeface {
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
    private var uthmanic: Typeface? = null

    /**
     * The face the mushaf page is set in: KFGQPC HAFS Uthmanic Script, the font of the Madinah
     * printed mushaf itself, bundled unmodified under its own licence. The reader's Amiri choice
     * still wins when the reader picked it.
     */
    /**
     * SPEC: the end-of-ayah ornament is the printed one, and it is drawn by the face that carries
     * it: Amiri Quran sets U+06DD with the number inside it, the way the Madinah page prints it.
     */
    private var quranMark: Typeface? = null

    fun ayahMark(context: Context): Typeface {
        quranMark?.let { return it }
        val tf = try {
            Typeface.createFromAsset(context.assets, "fonts/AmiriQuran.ttf")
        } catch (e: Exception) {
            mushaf(context)
        }
        quranMark = tf
        return tf
    }

    fun mushaf(context: Context): Typeface {
        if (Prefs.quranFontFamily == "amiri") return displayLight(context)
        uthmanic?.let { return it }
        val tf = ResourcesCompat.getFont(context, R.font.quran_uthmanic_hafs) ?: script(context)
        uthmanic = tf
        return tf
    }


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
