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

    /**
     * A tag for a view whose text is an identifier - a file name, a link, an address. Those are
     * not numbers: `adhan_makkah.mp3` must read the way it does on the device, so [applyTo]
     * leaves a tagged view alone. A number the app formats still goes through [of].
     */
    private val IDENTIFIER = Any()

    /** Marks a view's text as an identifier, so [applyTo] never converts its digits. */
    fun keepAsIs(view: android.view.View) {
        view.tag = IDENTIFIER
    }

    /**
     * Converts every text under [root] that still shows a Latin digit, so a number that came
     * from the platform or a formatter cannot sit next to one that came from [of].
     * An EditText is left alone: the user is typing there, and moving the cursor is not ours.
     */
    fun applyTo(root: android.view.View) {
        if (!arabic) return
        val pending = ArrayDeque<android.view.View>()
        pending.addLast(root)
        while (pending.isNotEmpty()) {
            val view = pending.removeLast()
            if (view is android.view.ViewGroup) {
                for (i in 0 until view.childCount) pending.addLast(view.getChildAt(i))
            }
            if (view is android.widget.TextView && view !is android.widget.EditText) {
                // A file name, a link or an address is an identifier: it keeps its own digits.
                if (view.tag === IDENTIFIER) continue
                val text = view.text ?: continue
                var latin = false
                for (c in text) if (c in '0'..'9') { latin = true; break }
                if (latin) view.text = of(text.toString())
            }
        }
    }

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
