package com.gprayer.app.core

import android.content.Context
import android.content.res.Configuration
import android.os.Build
import java.util.Locale

/** In-app language. Arabic is the default whatever the phone is set to; English is opt-in. */
object LocaleHelper {

    /** The interfaces b40 ships: Arabic and English only. A stored tag outside this list falls back to Arabic. */
    val SUPPORTED = listOf("ar", "en")

    fun tag(): String {
        val picked = Prefs.language.lowercase(java.util.Locale.ROOT).take(2)
        return if (picked in SUPPORTED) picked else "ar"
    }

    fun locale(context: Context): Locale {
        val tag = tag()
        return if (tag == "ar") Locale.forLanguageTag("ar-EG") else Locale.forLanguageTag(tag)
    }

    /** Clock times and dates follow the in-app language: Arabic-Indic in Arabic, Latin in English. */
    fun numberLocale(context: Context): Locale {
        // SPEC: Arabic-Indic digits belong to Arabic alone; every other interface counts in the
        // Latin digits it reads. A French screen was showing «٥:١٢».
        return if (tag() == "ar") Locale.forLanguageTag("ar-EG-u-nu-arab") else locale(context)
    }

    fun isRtl(context: Context): Boolean = locale(context).language in setOf("ar", "ur")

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
        // SPEC: the user's decision (19 Dec) - every shipped language keeps its own locale; only
        // Arabic pins a region. The other languages were all being turned into English here.
        val locale = if (tag == "ar") Locale.forLanguageTag("ar-EG") else Locale.forLanguageTag(tag)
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
