package com.gprayer.app.core

import androidx.annotation.StringRes
import com.gprayer.app.R

/** The five prayers plus sunrise (shown in the day list, not a prayer). */
enum class Prayer(@StringRes val labelRes: Int, val key: String, val isPrayer: Boolean) {
    FAJR(R.string.prayer_fajr, "fajr", true),
    SUNRISE(R.string.prayer_sunrise, "sunrise", false),
    DHUHR(R.string.prayer_dhuhr, "dhuhr", true),
    ASR(R.string.prayer_asr, "asr", true),
    MAGHRIB(R.string.prayer_maghrib, "maghrib", true),
    ISHA(R.string.prayer_isha, "isha", true);

    companion object {
        /** The five prayers, in order. */
        val five: List<Prayer> = listOf(FAJR, DHUHR, ASR, MAGHRIB, ISHA)

        /** Everything shown in the day list. */
        val all: List<Prayer> = listOf(FAJR, SUNRISE, DHUHR, ASR, MAGHRIB, ISHA)

        fun fromKey(key: String?): Prayer? = values().firstOrNull { it.key == key }
    }
}
