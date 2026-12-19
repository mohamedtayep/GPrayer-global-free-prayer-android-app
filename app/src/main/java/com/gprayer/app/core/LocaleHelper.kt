package com.gprayer.app.core

import android.content.Context
import android.content.res.Configuration
import android.os.Build
import java.util.Locale

/** In-app language. Arabic is the default whatever the phone is set to; the other seven are opt-in. */
object LocaleHelper {

    /**
     * Every interface the app ships. `resConfigs` in app/build.gradle and the two language
     * pickers all read this one list, so a language cannot be built into the APK and be missing
     * from the picker, or be offered and have no resources behind it.
     */
    val SUPPORTED = listOf("ar", "en", "fr", "es", "tr", "ru", "in", "ur")

    /** Each language named in its own script, so a reader finds theirs whatever the screen says. */
    val DISPLAY: List<Pair<String, String>> = listOf(
        "ar" to "العربية",
        "en" to "English",
        "fr" to "Français",
        "es" to "Español",
        "tr" to "Türkçe",
        "ru" to "Русский",
        "in" to "Bahasa Indonesia",
        "ur" to "اردو"
    )

    fun tag(): String {
        val picked = Prefs.language.lowercase(java.util.Locale.ROOT).take(2)
        return if (picked in SUPPORTED) picked else "ar"
    }

    /**
     * Arabic pins Egypt; every other tag keeps its own locale. Indonesian is built from the
     * legacy `in` qualifier, which is the folder its strings live in, so the tag is used as is.
     */
    fun localeFor(tag: String): Locale =
        if (tag == "ar") Locale.forLanguageTag("ar-EG") else Locale.forLanguageTag(tag)

    fun locale(context: Context): Locale = localeFor(tag())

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
        val locale = localeFor(tag)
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
