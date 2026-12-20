package com.gprayer.app.core

import android.content.Context
import android.content.res.Configuration
import android.os.Build
import java.util.Locale

/** In-app language. Arabic is the default whatever the phone is set to; English is opt-in. */
object LocaleHelper {

    /**
     * Every interface the app ships. `resConfigs` in app/build.gradle and both language pickers
     * read this one list, so a language can never be built in and missing from the picker, or
     * offered with no resources behind it.
     */
    val SUPPORTED = listOf(
        "ar", "en", "fr", "es", "tr", "ru", "in", "ur",
        "de", "it", "pt", "nl", "pl", "zh", "ja", "ko", "fa", "bn", "ms", "hi", "sw", "ha"
    )

    /** Each language named in its own script, so a reader finds theirs whatever the screen says. */
    val DISPLAY: List<Pair<String, String>> = listOf(
        "ar" to "العربية",
        "en" to "English",
        "fr" to "Français",
        "es" to "Español",
        "tr" to "Türkçe",
        "ru" to "Русский",
        "in" to "Bahasa Indonesia",
        "ur" to "اردو",
        "de" to "Deutsch",
        "it" to "Italiano",
        "pt" to "Português",
        "nl" to "Nederlands",
        "pl" to "Polski",
        "zh" to "中文",
        "ja" to "日本語",
        "ko" to "한국어",
        "fa" to "فارسی",
        "bn" to "বাংলা",
        "ms" to "Bahasa Melayu",
        "hi" to "हिन्दी",
        "sw" to "Kiswahili",
        "ha" to "Hausa"
    )

    fun tag(): String {
        val picked = Prefs.language.lowercase(java.util.Locale.ROOT).take(2)
        return if (picked in SUPPORTED) picked else "ar"
    }

    fun locale(context: Context): Locale = localeFor(tag())

    /** Arabic is Egyptian Arabic; every other interface is its own tag, unchanged. */
    private fun localeFor(tag: String): Locale =
        if (tag == "ar") Locale.forLanguageTag("ar-EG") else Locale.forLanguageTag(tag)

    /** Clock times and dates follow the in-app language: Arabic-Indic in Arabic, Latin in English. */
    fun numberLocale(context: Context): Locale {
        return when (val tag = tag()) {
            // SPEC: design handoff §7.5 — Arabic-Indic digits in every Arabic screen, and only
            // there: German or Chinese clocks were reading ١٢:٣٤ because everything but English
            // was handed the Arabic digit set.
            "ar" -> Locale.forLanguageTag("ar-EG-u-nu-arab")
            else -> localeFor(tag)
        }
    }

    // SPEC: Persian and Urdu read right to left too, not only Arabic.
    fun isRtl(context: Context): Boolean = locale(context).language in setOf("ar", "fa", "ur")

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
        // SPEC: the interface follows the language the reader picked. This used to be Arabic or
        // English and nothing else - every other language fell back to English however many
        // packs the APK carried, which is why the eight interfaces never really appeared.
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
