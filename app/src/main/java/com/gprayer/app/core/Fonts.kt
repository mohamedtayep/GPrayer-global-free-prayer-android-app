package com.gprayer.app.core

import android.content.Context
import android.graphics.Typeface
import android.widget.TextView
import androidx.core.content.res.ResourcesCompat
import com.gprayer.app.R

/**
 * SPEC: the user's decision (19 Dec) - "راعي إن الخطوط متواجدة على كل الأجهزة ... وياريت توحّد
 * خط للتطبيق بالكامل". Every letter the interface draws comes from a font that ships inside the
 * app, so a phone with a different set of system fonts cannot change a shape, break a joining or
 * draw a box where a letter should be.
 *
 * Three faces, all bundled, chosen by the script the interface is being read in:
 *  - Tajawal carries Arabic and Latin: ar, en, es, fr, id;
 *  - Amiri carries the Urdu letters Tajawal has none of (ٹ ڈ ڑ ک ں ھ ہ ۂ ۃ ی ے ۓ ۔);
 *  - Noto Sans carries Cyrillic and the Turkish letters Tajawal lacks (Ğ ğ İ Ş ş).
 *
 * The mushaf's own face is content, not interface: [mushaf] and [script] never change here.
 * All are SIL OFL 1.1. Noto Sans ships subsetted to Latin, Latin-1, Latin Extended-A, Cyrillic
 * and punctuation: 46 KB a weight instead of the 1 MB full face.
 */
object Fonts {
    private var tajawalReg: Typeface? = null
    private var tajawalBld: Typeface? = null
    private var amiriReg: Typeface? = null
    private var amiriBld: Typeface? = null
    private var latinReg: Typeface? = null
    private var latinBld: Typeface? = null
    private var hafsReg: Typeface? = null
    private var scriptReg: Typeface? = null
    private var scriptBld: Typeface? = null

    /** The language being read. Not cached: the reader can change language without restarting. */
    private fun tag(): String = LocaleHelper.tag()

    /** Urdu writes letters Tajawal does not carry, so the whole interface switches to Amiri. */
    private fun urduScript(): Boolean = tag() == "ur"

    /** Russian needs Cyrillic and Turkish needs Ğ ğ İ Ş ş: neither is in Tajawal. */
    private fun latinScript(): Boolean = tag() == "ru" || tag() == "tr"

    fun regular(context: Context): Typeface = uiFace(context, bold = false)

    fun bold(context: Context): Typeface = uiFace(context, bold = true)

    /**
     * The interface's body face for this language. Amiri stays available as the body face of the
     * royal theme, but it cannot draw Cyrillic, so a Russian interface never asks for it.
     */
    private fun uiFace(context: Context, bold: Boolean): Typeface {
        if (urduScript()) return if (bold) amiri(context, true) else amiri(context, false)
        if (latinScript()) return if (bold) latin(context, true) else latin(context, false)
        if (Prefs.theme.amiriBody) return if (bold) display(context) else displayLight(context)
        return if (bold) tajawal(context, true) else tajawal(context, false)
    }

    fun display(context: Context): Typeface =
        if (latinScript()) latin(context, true) else amiri(context, true)

    fun displayLight(context: Context): Typeface =
        if (latinScript()) latin(context, false) else amiri(context, false)

    /**
     * SPEC: one riwaya ships - Hafs - so the mushaf always uses its own face: Scheherazade New
     * for complete tashkeel, or Amiri when the reader picks it. This is content, not interface.
     * It asks for Amiri directly rather than through displayLight(): that one answers in the
     * Latin face on a Russian or Turkish interface, which would leave the mushaf with no Arabic.
     */
    fun mushaf(context: Context): Typeface = when (Prefs.quranFontFamily) {
        "amiri" -> amiri(context, false)
        "scheherazade" -> script(context)
        // SPEC (spec-page-styles): the printed page's own face, shipped unmodified.
        else -> hafs(context)
    }

    /** KFGQPC Hafs V3.0, the Complex's own face, as the page spec requires. */
    fun hafs(context: Context): Typeface {
        hafsReg?.let { return it }
        val tf = ResourcesCompat.getFont(context, R.font.kfgqpc_hafs) ?: script(context)
        hafsReg = tf
        return tf
    }

    fun script(context: Context): Typeface {
        scriptReg?.let { return it }
        val tf = ResourcesCompat.getFont(context, R.font.scheherazade_regular) ?: amiri(context, false)
        scriptReg = tf
        return tf
    }

    fun scriptBold(context: Context): Typeface {
        scriptBld?.let { return it }
        val tf = ResourcesCompat.getFont(context, R.font.scheherazade_bold) ?: amiri(context, true)
        scriptBld = tf
        return tf
    }

    private fun tajawal(context: Context, bold: Boolean): Typeface {
        val cached = if (bold) tajawalBld else tajawalReg
        cached?.let { return it }
        val tf = ResourcesCompat.getFont(
            context, if (bold) R.font.tajawal_bold else R.font.tajawal_regular
        ) ?: amiri(context, bold)
        if (bold) tajawalBld = tf else tajawalReg = tf
        return tf
    }

    private fun amiri(context: Context, bold: Boolean): Typeface {
        val cached = if (bold) amiriBld else amiriReg
        cached?.let { return it }
        val tf = ResourcesCompat.getFont(
            context, if (bold) R.font.amiri_bold else R.font.amiri_regular
        ) ?: Typeface.create(Typeface.SERIF, if (bold) Typeface.BOLD else Typeface.NORMAL)
        if (bold) amiriBld = tf else amiriReg = tf
        return tf
    }

    private fun latin(context: Context, bold: Boolean): Typeface {
        val cached = if (bold) latinBld else latinReg
        cached?.let { return it }
        val tf = ResourcesCompat.getFont(
            context, if (bold) R.font.ui_latin_bold else R.font.ui_latin_regular
        ) ?: tajawal(context, bold)
        if (bold) latinBld = tf else latinReg = tf
        return tf
    }

    /**
     * SPEC: a screen laid out with one of the app's own interface faces has to follow a change of
     * language, or an Urdu letter would be drawn by a face that has no glyph for it. The mushaf's
     * face is not in this list: a page of the Quran keeps its own font.
     */
    fun followsLanguage(context: Context, tf: Typeface?): Boolean {
        if (tf == null || tf == Typeface.DEFAULT || tf == Typeface.DEFAULT_BOLD) return true
        if (tf == tajawal(context, false) || tf == tajawal(context, true)) return true
        if (tf == latin(context, false) || tf == latin(context, true)) return true
        // Amiri is the Urdu body face, and the one face that cannot draw Russian or Turkish.
        if ((urduScript() || latinScript()) &&
            (tf == amiri(context, false) || tf == amiri(context, true))
        ) {
            return true
        }
        return false
    }

    /** A face that was already the bold one, so a swap keeps the weight the screen asked for. */
    fun isBoldFace(context: Context, tf: Typeface?): Boolean {
        if (tf == null) return false
        return tf == Typeface.DEFAULT_BOLD ||
            tf == tajawal(context, true) ||
            tf == amiri(context, true) ||
            tf == latin(context, true)
    }

    /** True for the bundled Latin/Cyrillic face, whose line box is not the app's own. */
    fun isLatinFace(context: Context, tf: Typeface?): Boolean {
        if (tf == null) return false
        return tf == latin(context, false) || tf == latin(context, true)
    }

    /**
     * SPEC: Noto Sans reports a 1.362 em line box against Tajawal's 1.000 em. Left alone, a
     * Turkish or Russian screen would space every line 36% wider than the same screen in English.
     * Setting the multiplier to this puts the box back at the app's own height, so a change of
     * language never re-spaces a screen.
     */
    const val LATIN_LINE_FIX = 0.734f

    fun body(view: TextView, context: Context, isBold: Boolean = false) {
        view.typeface = if (isBold) bold(context) else regular(context)
    }

    fun headline(view: TextView, context: Context) {
        view.typeface = display(context)
    }

    /**
     * SPEC: a screen title is an interface heading, not calligraphy — Tajawal Bold. headline()
     * stays what it was: it is also the face of the numbers a person reads, and those are Amiri.
     */
    fun title(view: TextView, context: Context) {
        view.typeface = tajawal(context, true)
    }
}
