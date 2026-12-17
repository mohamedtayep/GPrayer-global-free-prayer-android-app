package com.gprayer.app.core

import androidx.annotation.StringRes
import com.batoulapps.adhan.CalculationMethod
import com.batoulapps.adhan.CalculationParameters
import com.batoulapps.adhan.HighLatitudeRule
import com.batoulapps.adhan.Madhab
import com.gprayer.app.R

/** Calculation methods offered in the app, mapped onto Adhan's presets. */
enum class CalcMethod(val key: String, @StringRes val labelRes: Int) {
    EGYPTIAN("egyptian", R.string.method_egyptian),
    UMM_AL_QURA("umm_al_qura", R.string.method_umm_al_qura),
    MWL("mwl", R.string.method_mwl),
    KARACHI("karachi", R.string.method_karachi),
    ISNA("isna", R.string.method_isna),
    DIYANET("diyanet", R.string.method_diyanet),
    DUBAI("dubai", R.string.method_dubai),
    KUWAIT("kuwait", R.string.method_kuwait),
    QATAR("qatar", R.string.method_qatar),
    SINGAPORE("singapore", R.string.method_singapore);

    /** Adhan 1.2.x has no Diyanet preset; Turkey uses 18° / 17° which is Diyanet's own pair. */
    fun parameters(): CalculationParameters = when (this) {
        EGYPTIAN -> CalculationMethod.EGYPTIAN.parameters
        UMM_AL_QURA -> CalculationMethod.UMM_AL_QURA.parameters
        MWL -> CalculationMethod.MUSLIM_WORLD_LEAGUE.parameters
        KARACHI -> CalculationMethod.KARACHI.parameters
        ISNA -> CalculationMethod.NORTH_AMERICA.parameters
        DIYANET -> CalculationParameters(18.0, 17.0, CalculationMethod.OTHER)
        DUBAI -> CalculationMethod.DUBAI.parameters
        KUWAIT -> CalculationMethod.KUWAIT.parameters
        QATAR -> CalculationMethod.QATAR.parameters
        SINGAPORE -> CalculationMethod.SINGAPORE.parameters
    }

    companion object {
        fun fromKey(key: String?): CalcMethod = values().firstOrNull { it.key == key } ?: EGYPTIAN
    }
}

enum class AsrMadhab(val key: String, @StringRes val labelRes: Int) {
    SHAFI("shafi", R.string.madhab_shafi),
    HANAFI("hanafi", R.string.madhab_hanafi);

    fun adhan(): Madhab = if (this == HANAFI) Madhab.HANAFI else Madhab.SHAFI

    companion object {
        fun fromKey(key: String?): AsrMadhab = values().firstOrNull { it.key == key } ?: SHAFI
    }
}

enum class HighLat(val key: String, @StringRes val labelRes: Int) {
    MIDDLE("middle", R.string.highlat_middle),
    SEVENTH("seventh", R.string.highlat_seventh),
    ANGLE("angle", R.string.highlat_angle);

    fun adhan(): HighLatitudeRule = when (this) {
        MIDDLE -> HighLatitudeRule.MIDDLE_OF_THE_NIGHT
        SEVENTH -> HighLatitudeRule.SEVENTH_OF_THE_NIGHT
        ANGLE -> HighLatitudeRule.TWILIGHT_ANGLE
    }

    companion object {
        fun fromKey(key: String?): HighLat = values().firstOrNull { it.key == key } ?: MIDDLE
    }
}

/** Where the adhan sound comes from. */
sealed class AdhanSound {
    /** No playback: the prayer alert notification is all the user gets. */
    object None : AdhanSound()

    /** One of the three bundled recordings (1..3). */
    data class Bundled(val id: Int) : AdhanSound()

    /** A file the user picked on the device. */
    data class DeviceFile(val uri: String) : AdhanSound()

    fun encode(): String = when (this) {
        None -> "none"
        is Bundled -> "bundle:$id"
        is DeviceFile -> "uri:$uri"
    }

    companion object {
        const val COUNT = 3

        fun resId(id: Int): Int = when (id) {
            2 -> R.raw.adhan_2
            3 -> R.raw.adhan_3
            else -> R.raw.adhan_1
        }

        fun decode(raw: String?): AdhanSound = when {
            raw == null || raw.isEmpty() -> Bundled(1)
            raw == "none" -> None
            raw == "bundled" || raw == "default" -> Bundled(1)
            raw.startsWith("bundle:") -> Bundled(raw.removePrefix("bundle:").toIntOrNull()?.coerceIn(1, COUNT) ?: 1)
            raw.startsWith("uri:") -> DeviceFile(raw.removePrefix("uri:"))
            else -> Bundled(1)
        }
    }
}

/** What happens when a prayer time arrives, chosen per prayer. */
enum class PrayerMode(val key: String) {
    ADHAN("adhan"),
    VIBRATE("vibrate"),
    SILENT("silent");

    companion object {
        fun fromKey(raw: String?): PrayerMode = values().firstOrNull { it.key == raw } ?: ADHAN
    }
}
