package com.gprayer.app.core

import android.content.Context
import android.content.res.Configuration
import android.os.Build
import java.util.Locale

/** In-app language. Arabic is the default whatever the phone is set to; English is opt-in. */
object LocaleHelper {

    fun tag(): String = when (Prefs.language) {
        "en" -> "en"
        else -> "ar"
    }

    fun locale(context: Context): Locale {
        return when (tag()) {
            "en" -> Locale.ENGLISH
            else -> Locale.forLanguageTag("ar-EG")
        }
    }

    /** Numbers and clock times keep Latin digits in Arabic too, which is how prayer tables are printed. */
    fun numberLocale(context: Context): Locale {
        return when (tag()) {
            "en" -> Locale.US
            else -> Locale.forLanguageTag("ar-EG-u-nu-latn")
        }
    }

    fun isRtl(context: Context): Boolean = locale(context).language == "ar"

    private fun systemLocale(context: Context): Locale {
        val config = context.resources.configuration
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N) {
            config.locales[0]
        } else {
            @Suppress("DEPRECATION")
            config.locale
        }
    }

    fun wrap(base: Context): Context {
        val tag = tag()
        val locale = if (tag == "ar") Locale.forLanguageTag("ar-EG") else Locale.ENGLISH
        Locale.setDefault(locale)
        val config = Configuration(base.resources.configuration)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N) {
            config.setLocale(locale)
            config.setLayoutDirection(locale)
        } else {
            @Suppress("DEPRECATION")
            config.locale = locale
            @Suppress("DEPRECATION")
            config.setLayoutDirection(locale)
        }
        return base.createConfigurationContext(config)
    }

    /** A context whose strings follow the in-app language, for widgets and notifications. */
    fun localized(context: Context): Context {
        Prefs.init(context)
        return wrap(context)
    }
}
