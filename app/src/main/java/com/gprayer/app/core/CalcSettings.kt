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
        DIYANET -> CalculationParameters(18.0, 17.0, CalculationMethod.OTHER).apply {
            // Diyanet publishes its own minute adjustments; without them Turkey drifts.
            val a = com.batoulapps.adhan.PrayerAdjustments()
            a.fajr = 0
            a.sunrise = -7
            a.dhuhr = 5
            a.asr = 4
            a.maghrib = 7
            a.isha = 0
            withMethodAdjustments(a)
        }
        DUBAI -> CalculationMethod.DUBAI.parameters
        KUWAIT -> CalculationMethod.KUWAIT.parameters
        QATAR -> CalculationMethod.QATAR.parameters
        SINGAPORE -> CalculationMethod.SINGAPORE.parameters
    }

    companion object {
        fun fromKey(key: String?): CalcMethod = values().firstOrNull { it.key == key } ?: EGYPTIAN

        /**
         * SPEC: the method follows the city's own country, so a reader in Riyadh gets Umm
         * al-Qura without touching a setting. Every row says where it comes from.
         *
         * Country → method → source
         */
        fun forCountry(code: String?): CalcMethod? = when (code?.uppercase()) {
            // Egypt — Egyptian General Authority of Survey (the app's historical default).
            "EG" -> EGYPTIAN
            // Saudi Arabia — Umm al-Qura calendar, the kingdom's official reckoning.
            "SA" -> UMM_AL_QURA
            // United Arab Emirates — Dubai's official calendar.
            "AE" -> DUBAI
            // Kuwait — Kuwait's official calendar.
            "KW" -> KUWAIT
            // Qatar — Qatar's official calendar.
            "QA" -> QATAR
            // Singapore — Singapore's official (20° / 18°) reckoning.
            "SG" -> SINGAPORE
            // Pakistan, India, Bangladesh — University of Islamic Sciences, Karachi.
            "PK", "IN", "BD" -> KARACHI
            // United States, Canada — ISNA (North America).
            "US", "CA" -> ISNA
            // Turkey — Diyanet's own pair (18° / 17°).
            "TR" -> DIYANET
            // Indonesia, Malaysia, Brunei — Kemenag / JAKIM use 20° / 18°, which is exactly
            // the Singapore preset in Adhan; no separate preset is needed.
            "ID", "MY", "BN" -> SINGAPORE
            // Palestine — no single authority: Gaza historically follows Egypt, the West
            // Bank Jordan/Saudi. Rather than invent one, the league's reckoning is used and
            // the reader can change it.
            "PS" -> MWL
            // Everything else — Muslim World League.
            "GB", "FR", "DE", "NL", "BE", "SE", "NO", "DK", "ES", "IT", "AU", "NZ" -> MWL
            else -> null
        }

        /**
         * Sets the method from the place's country unless the reader chose one by hand.
         * A manual choice always wins and stays until they change it.
         */
        fun applyForPlace(context: android.content.Context, lat: Double, lon: Double) {
            if (Prefs.methodPickedByHand) return
            val code = CityLookup.countryAt(context, lat, lon) ?: return
            val method = forCountry(code) ?: return
            if (Prefs.method != method) {
                Prefs.method = method
                TimesRepository.resetCache()
            }
        }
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
        fun fromKey(key: String?): HighLat = values().firstOrNull { it.key == key } ?: ANGLE
    }
}

/** Where the adhan sound comes from. */
sealed class AdhanSound {
    /** No playback: the prayer alert notification is all the user gets. */
    object None : AdhanSound()

    /** The one bundled recording: the Madinah adhan. */
    data class Bundled(val id: Int) : AdhanSound()

    /** A file the user picked on the device. */
    data class DeviceFile(val uri: String) : AdhanSound()

    fun encode(): String = when (this) {
        None -> "none"
        is Bundled -> "bundle:$id"
        is DeviceFile -> "uri:$uri"
    }

    companion object {
        const val COUNT = 2

        /** The two tones the app ships: the full adhan and its short takbir, both Islam Sobhi. */
        fun resId(id: Int): Int = if (id == 2) R.raw.adhan_sobhi_short else R.raw.adhan_sobhi_full

        /**
         * هل الملف اللي اختاره المستخدم لسه مقروء؟ (بند محمد، ٢ يناير: الملف كان ممكن يتمسح
         * من التليفون والأذان يفضل صامت والضبط لسه بيعرض اسمه.)
         */
        fun readable(context: android.content.Context, uri: String): Boolean = try {
            val u = android.net.Uri.parse(uri)
            when (u.scheme) {
                "file" -> java.io.File(u.path ?: "").canRead()
                else -> context.contentResolver.openInputStream(u)?.use { true } ?: false
            }
        } catch (e: Exception) {
            false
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
