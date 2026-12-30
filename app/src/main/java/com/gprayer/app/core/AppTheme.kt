package com.gprayer.app.core

import com.gprayer.app.R

/** The two looks the user can pick from: White and Dark. */
enum class AppTheme(val key: String) {
    WHITE("white"),
    DARK("dark");

    val night: Boolean get() = this == DARK

    /** The two looks share one body font, so the Amiri variant is retired. */
    val amiriBody: Boolean get() = false

    val styleRes: Int
        get() = when (this) {
            WHITE -> R.style.Theme_Mawaqiti_White
            DARK -> R.style.Theme_Mawaqiti
        }

    companion object {
        fun fromKey(raw: String?): AppTheme =
            values().firstOrNull { it.key == raw || (raw == "light" && it == WHITE) } ?: DARK
    }
}
