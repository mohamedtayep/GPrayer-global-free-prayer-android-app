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
     * للرندر في الاختبارات بس: خطوط الأصول (Amiri / Scheherazade / Uthmanic) ما بتتشكّلش عربي
     * في Robolectric، فبنجبر كل الأوجه ترجع Cairo وقت اللقطة. التطبيق نفسه ما بيتأثرش.
     */
    internal var renderOverride = false
    private var overrideFace: android.graphics.Typeface? = null

    private fun override(context: Context): Typeface {
        overrideFace?.let { return it }
        // Robolectric: خط النظام (Noto) هو الوحيد اللي بيتشكّل عربي صح في الرندر
        val tf = android.graphics.Typeface.DEFAULT
        overrideFace = tf
        return tf
    }

    fun regular(context: Context): Typeface {
        if (renderOverride) return override(context)
        if (Prefs.theme.amiriBody) return displayLight(context)
        regular?.let { return it }
        val tf = ResourcesCompat.getFont(context, R.font.cairo_regular) ?: Typeface.DEFAULT
        regular = tf
        return tf
    }

    fun bold(context: Context): Typeface {
        if (renderOverride) return override(context)
        if (Prefs.theme.amiriBody) return display(context)
        bold?.let { return it }
        val tf = ResourcesCompat.getFont(context, R.font.cairo_bold) ?: Typeface.DEFAULT_BOLD
        bold = tf
        return tf
    }

    fun display(context: Context): Typeface {
        if (renderOverride) return override(context)
        displayBold?.let { return it }
        val tf = ResourcesCompat.getFont(context, R.font.amiri_bold) ?: Typeface.DEFAULT_BOLD
        displayBold = tf
        return tf
    }

    fun displayLight(context: Context): Typeface {
        if (renderOverride) return override(context)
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

    /** The approved icon set: Material Symbols outlined, kept to the icons the app uses. */
    private var symbolsFace: android.graphics.Typeface? = null

    fun symbols(context: android.content.Context): android.graphics.Typeface {
        symbolsFace?.let { return it }
        val face = try {
            android.graphics.Typeface.createFromAsset(context.assets, "fonts/MaterialSymbolsIcons.ttf")
        } catch (e: Exception) {
            android.graphics.Typeface.DEFAULT
        }
        symbolsFace = face
        return face
    }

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

    /** Writes a bundled face to the cache as a file, which the fallback builder needs. */
    private fun fontFile(context: Context, resId: Int, name: String): java.io.File {
        val out = java.io.File(context.cacheDir, name)
        if (out.length() > 0L) return out
        context.resources.openRawResource(resId).use { input ->
            out.outputStream().use { input.copyTo(it) }
        }
        return out
    }

    private fun fontFile(context: Context, asset: String, name: String): java.io.File {
        val out = java.io.File(context.cacheDir, name)
        if (out.length() > 0L) return out
        context.assets.open(asset).use { input ->
            out.outputStream().use { input.copyTo(it) }
        }
        return out
    }

    /**
     * The page face: the printed Hafs face, with Amiri Quran behind it for the marks the Hafs face
     * has no glyph for - U+06DF, U+06E0, U+06E1, U+06E2, U+06E5, U+06E6, U+06ED. Amiri Quran draws
     * them as the print does, small round signs above the letter; without it U+06E0 came out as a
     * fat white filled circle.
     */
    fun mushaf(context: Context): Typeface {
        if (renderOverride) return override(context)
        if (Prefs.quranFontFamily == "amiri") return displayLight(context)
        uthmanic?.let { return it }
        // SPEC: the page is set in Amiri Quran. It is the only bundled face that draws the
        // Uthmanic small marks the way the print does: U+06E0 comes out as the small round zero
        // above the letter, while KFGQPC Hafs V30 draws it as a fat filled disc.
        val tf = ayahMark(context)
        uthmanic = tf
        return tf
    }


    fun script(context: Context): Typeface {
        if (renderOverride) return override(context)
        scriptRegular?.let { return it }
        val tf = ResourcesCompat.getFont(context, R.font.scheherazade_regular) ?: displayLight(context)
        scriptRegular = tf
        return tf
    }

    fun scriptBold(context: Context): Typeface {
        if (renderOverride) return override(context)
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
