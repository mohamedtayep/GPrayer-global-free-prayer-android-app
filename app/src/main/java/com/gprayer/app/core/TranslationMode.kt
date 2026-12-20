package com.gprayer.app.core

import android.content.Context
import com.gprayer.app.R

/**
 * SPEC: the user's decision (20 Dec) - the page reads in three ways, and they are one setting:
 * the Arabic alone, the translation alone, or both together. The reader's settings and the top
 * row's globe show the same three, and both read this object, so the two can never disagree.
 *
 * The two flags the reader already reads stay the storage: a page with a translation column at
 * all (`translationOn`) and a page whose column is the only text on it (`translationPrimary`).
 * Nothing outside this object needs to know how the three are written down.
 */
object TranslationMode {

    /** The printed Arabic page: no translation column at all. */
    const val ARABIC = 0

    /** The translation alone: no Arabic on the page, and the column follows the translation. */
    const val TRANSLATION = 1

    /** The Arabic page with each verse's translation under it. */
    const val BOTH = 2

    fun of(context: Context): Int {
        Prefs.init(context)
        return when {
            !Prefs.translationOn && !Prefs.translationPrimary -> ARABIC
            Prefs.translationPrimary -> TRANSLATION
            else -> BOTH
        }
    }

    fun set(context: Context, mode: Int) {
        Prefs.init(context)
        when (mode) {
            ARABIC -> {
                Prefs.translationOn = false
                Prefs.translationPrimary = false
            }
            TRANSLATION -> {
                Prefs.translationOn = true
                Prefs.translationPrimary = true
            }
            else -> {
                Prefs.translationOn = true
                Prefs.translationPrimary = false
            }
        }
    }

    /** The three labels, in the order the control shows them: Arabic, translation, both. */
    fun labels(context: Context): List<String> = listOf(
        context.getString(R.string.translation_mode_arabic),
        context.getString(R.string.translation_mode_translation),
        context.getString(R.string.translation_mode_both)
    )
}
