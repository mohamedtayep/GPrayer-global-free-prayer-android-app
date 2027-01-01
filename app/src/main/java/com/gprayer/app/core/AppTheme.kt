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
        /**
         * أي مفتاح مش معروف بيرجّع الفاتح — الافتراضي في التطبيق فاتح. قبل كده كان
         * بيرجّع الغامق، والمفتاح القديم «aqsa» (اللي مش موجود في الـenum) كان بيودّي
         * كل مستخدم جديد على الوضع الغامق من غير ما يختاره.
         */
        fun fromKey(raw: String?): AppTheme =
            values().firstOrNull { it.key == raw || (raw == "light" && it == WHITE) } ?: WHITE
    }
}
