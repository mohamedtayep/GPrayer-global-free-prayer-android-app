package com.gprayer.app.core

/**
 * The one way the app writes numbers.
 *
 * SPEC: design handoff §7.5 and the user's decision (17 Dec) — Arabic-Indic digits (٥:١٢)
 * in every Arabic screen, Latin digits (5:12) in the English UI. One switch, set from the
 * in-app language, so a screen can never disagree with the screen next to it.
 *
 * Phone numbers and web links are written by the platform, never through here, so they
 * stay Latin whatever the language.
 */
object Digits {

    @Volatile private var arabic = false

    private val ARABIC = charArrayOf('٠', '١', '٢', '٣', '٤', '٥', '٦', '٧', '٨', '٩')

    /** Called wherever the app language is resolved (application start and every activity). */
    fun init(context: android.content.Context) {
        arabic = LocaleHelper.locale(context).language == "ar"
    }

    fun of(number: Int): String = of(number.toString())

    fun of(number: Long): String = of(number.toString())

    /** Converts the digits inside any already-formatted string (times, dates, counts). */
    fun of(text: String): String {
        if (!arabic) return text
        val out = StringBuilder(text.length)
        for (c in text) {
            out.append(if (c in '0'..'9') ARABIC[c - '0'] else c)
        }
        return out.toString()
    }
}
