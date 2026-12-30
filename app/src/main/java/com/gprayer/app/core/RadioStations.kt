package com.gprayer.app.core

/**
 * The live stations the radio screen offers - the whole list, in one place.
 *
 * Every URL is stored exactly as verified (HTTP 200, audio/mpeg, real bytes). radiojar and zeno
 * answer CDN nodes with a temporary token and redirect there, so the player follows the redirect
 * and never caches the redirected URL; only these strings are kept.
 */
data class RadioStation(
    val key: String,
    val name: String,
    val urls: List<String>
)

object RadioStations {

    /** Eleven stations: eight Qur'an/ruqya streams, three of the sheikhs' tafsir. */
    val all: List<RadioStation> = listOf(
        RadioStation(
            "quran_cairo",
            "إذاعة القرآن الكريم من القاهرة",
            listOf("https://stream.radiojar.com/8s5u5tpdtwzuv")
        ),
        RadioStation(
            "quran_saudi",
            "إذاعة القرآن الكريم – السعودية (مكة المكرمة)",
            listOf("https://stream.radiojar.com/0tpy1h0kxtzuv")
        ),
        RadioStation(
            "quran_mix",
            "الإذاعة العامة – متنوعة لمختلف القراء",
            listOf("https://backup.qurango.net/radio/mix")
        ),
        RadioStation(
            "quran_tarateel",
            "تراتيل قصيرة متميزة",
            listOf("https://backup.qurango.net/radio/tarateel")
        ),
        RadioStation(
            "quran_sakeenah",
            "إذاعة آيات السكينة",
            listOf("https://backup.qurango.net/radio/sakeenah")
        ),
        RadioStation(
            "quran_husary",
            "المصحف المرتل – محمود خليل الحصري",
            listOf("https://backup.qurango.net/radio/mahmoud_khalil_alhussary")
        ),
        RadioStation(
            "quran_ajmy",
            "أحمد العجمي",
            listOf("https://backup.qurango.net/radio/ahmad_alajmy")
        ),
        RadioStation(
            "sheikh_shaarawi",
            "إذاعة تفسير الشيخ الشعراوي",
            listOf("https://serverkw.quran-uni.com:8202/;*.mp3")
        ),
        RadioStation(
            "sheikh_nabulsi",
            "إذاعة تفسير القرآن – النابلسي والشعراوي",
            listOf("https://radio.quranradiotafsir.com/9992/stream")
        ),
        RadioStation(
            "quran_ruqya",
            "إذاعة الرقية الشرعية",
            listOf("https://backup.qurango.net/radio/roqiah")
        ),
        RadioStation(
            "sheikh_kishk",
            "إذاعة الشيخ عبد الحميد كشك",
            listOf("https://stream.zeno.fm/kenbwry5ttvtv")
        )
    )

    fun byKey(key: String?): RadioStation? = all.firstOrNull { it.key == key }
}
