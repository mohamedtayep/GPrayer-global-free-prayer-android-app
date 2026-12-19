package com.gprayer.app.core

import com.gprayer.app.R

/** The looks the user can pick from: White, Dark and Sepia. */
enum class AppTheme(val key: String) {
    WHITE("white"),
    DARK("dark"),
    SEPIA("sepia");

    val night: Boolean get() = this == DARK

    /** The two looks share one body font, so the Amiri variant is retired. */
    val amiriBody: Boolean get() = false

    val styleRes: Int
        get() = when (this) {
            WHITE -> R.style.Theme_Mawaqiti_White
            DARK -> R.style.Theme_Mawaqiti
            SEPIA -> R.style.Theme_Mawaqiti_Sepia
        }

    companion object {
        fun fromKey(raw: String?): AppTheme =
            values().firstOrNull { it.key == raw || (raw == "light" && it == WHITE) } ?: DARK
    }
}
