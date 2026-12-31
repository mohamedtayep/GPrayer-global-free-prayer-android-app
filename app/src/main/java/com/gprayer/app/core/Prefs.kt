package com.gprayer.app.core

import android.content.Context
import android.content.SharedPreferences
import java.util.TimeZone

/**
 * All app state lives in one SharedPreferences file. Nothing leaves the device.
 */
object Prefs {

    /** SPEC (محمد، ٢٩ ديسمبر): أربع سرعات للتمرير التلقائي — ثواني الصفحة. */
    val AUTO_SCROLL_SECONDS = intArrayOf(60, 90, 120, 180)

    /** أقرب درجة من الأربعة لثواني محفوظة قديمة. */
    fun nearestAutoScrollLevel(seconds: Int): Int {
        var best = 1
        var bestDiff = Int.MAX_VALUE
        AUTO_SCROLL_SECONDS.forEachIndexed { index, value ->
            val diff = kotlin.math.abs(value - seconds)
            if (diff < bestDiff) { bestDiff = diff; best = index + 1 }
        }
        return best
    }

    /** الاختيارات المسموحة للتنبيه قبل الأذان: مقفول · ٥ · ١٠ دقايق. */
    val PRE_ALERT_OPTIONS = intArrayOf(0, 5, 10, 15)
    private const val FILE = "mawaqiti_prefs"

    private const val K_LAT = "lat"
    private const val K_LON = "lon"
    private const val K_CITY = "city"
    private const val K_COUNTRY = "country"
    private const val K_HAS_LOCATION = "has_location"
    private const val K_METHOD = "method"
    private const val K_MADHAB = "madhab"
    private const val K_HIGHLAT = "highlat"
    private const val K_LANG = "language"
    private const val K_THEME = "theme"
    private const val K_WIDGET_THEME = "widget_theme"
    private const val K_HIJRI_OFFSET = "hijri_offset"
    private const val K_ADHAN_ENABLED = "adhan_enabled"
    private const val K_ADHAN_SOUND = "adhan_sound"
    private const val K_NOTIFY_ENABLED = "notify_enabled"
    private const val K_VIBRATE = "vibrate"
    private const val K_FIRST_RUN = "first_run_done"
    private const val K_TZ_OVERRIDE = "tz_override"
    private const val K_QURAN_SIZE = "quran_font_size"
    private const val K_TAJWEED = "tajweed_on"
    private const val K_QURAN_SURAH = "quran_bookmark_surah"
    private const val K_QURAN_AYAH = "quran_bookmark_ayah"
    private const val K_WIDGET_STYLE = "widget_style"
    private const val K_ONBOARDED = "onboarded"

    /** The country of the chosen place, which is what the calculation method follows. */
    var country: String
        get() = p().getString(K_COUNTRY, "EG").orEmpty()
        set(value) { p().edit().putString(K_COUNTRY, value.uppercase()).commit() }

    fun countryCodeOrDefault(): String = country.ifBlank { "EG" }

    /** The riwayat the app ships, in the order the index offers them. */
    val RIWAYAT = listOf("hafs")

    /** A neutral starting point until the app has a fix: Cairo. */
    const val DEFAULT_LAT = 30.0444
    const val DEFAULT_LON = 31.2357
    const val DEFAULT_CITY = "القاهرة"

    private var sp: SharedPreferences? = null
    private var spOwner: Context? = null

    fun init(context: Context) {
        // Re-open when the application instance changes. In the app that never happens; under a
        // test runner each test gets a fresh application, and a cached handle from the previous
        // one silently swallowed every write — which is how a stored setting read back as zero.
        val app = context.applicationContext
        if (sp == null || spOwner !== app) {
            sp = app.getSharedPreferences(FILE, Context.MODE_PRIVATE)
            spOwner = app
            // الهجرة مرة واحدة عند الفتح، قبل أي اختيار من المستخدم — مش عند أول قراءة
            // للتوقيت (كانت بتمسح التوقيت اللي المستخدم لسه مختاره).
            clearLegacyZoneOnce()
        }
    }

    private fun p(): SharedPreferences {
        val s = sp ?: throw IllegalStateException("Prefs.init() was not called")
        return s
    }

    var lat: Double
        get() = p().getString(K_LAT, null)?.toDoubleOrNull() ?: DEFAULT_LAT
        // commit: الموضع بيتكتب مرة عند اختيار المدينة/تحديث الموقع، ولازم يبقى مقروء
        // فورًا في نفس العملية (حساب التوقيت والمنطقة بيقراه بعديه مباشرة).
        set(value) { p().edit().putString(K_LAT, value.toString()).commit() }

    var lon: Double
        get() = p().getString(K_LON, null)?.toDoubleOrNull() ?: DEFAULT_LON
        set(value) { p().edit().putString(K_LON, value.toString()).commit() }

    /** دقة القراءة اللي المكان المحفوظ اتبنى عليها (بالمتر، ٠ = مش معروفة). */
    var placeAccuracy: Float
        get() = p().getFloat("place_accuracy_m", 0f)
        set(value) = p().edit().putFloat("place_accuracy_m", value).apply()

    /** True once the reader chose a calculation method by hand: the country map stands back. */
    var methodPickedByHand: Boolean
        get() = p().getBoolean("method_by_hand", false)
        // commit مش apply: الاختيار اليدوي بيتكتب مرة واحدة، ولازم يتقرا في نفس اللحظة
        // (اختبارات Robolectric وخدمة الخلفية بيفتحوا الملف في عملية/نسخة تانية).
        set(value) { p().edit().putBoolean("method_by_hand", value).commit() }

    /** True once the reader picked a city by hand; auto-detection then leaves it alone. */
    var cityManual: Boolean
        get() = p().getBoolean("city_manual", false)
        set(value) = p().edit().putBoolean("city_manual", value).apply()

    /** المكان اتظبط فعلًا (اختيار يدوي أو GPS)؟ الودجت مايعرضش أرقام قبل كده. */
    fun isPlaceConfigured(): Boolean = cityManual || hasLocation

    /**
     * المنطقة الزمنية اللي اتحفظت مع المكان وقت ما المكان اتحدد.
     * فاضية = المكان مش متحقق، والودجت مايحسبش وقت.
     */
    var placeZone: String
        get() = p().getString("place_zone", "").orEmpty()
        set(value) = p().edit().putString("place_zone", value).apply()

    /** يثبّت المنطقة الحالية مع الإحداثيات الحالية — بيتنادى مع كل تغيير مكان. */
    fun rememberPlaceZone() {
        val id = runCatching { zone().id }.getOrNull()
        if (!id.isNullOrBlank()) placeZone = id
        // SPEC: مكان اتحدد بفعل المستخدم في النسخة دي. الإعدادات المستعادة من نسخة أقدم
        // ممكن يكون فيها مدينة محفوظة من غير ما حد يختارها، والودجت مايعرضش رقم عليها.
        placeChosen = true
    }

    /**
     * هل المستخدم اختار مدينته فعلًا في النسخة دي؟
     * بيتفعّل مع أول اختيار مدينة أو أول تحديد GPS، ومش بيتبعت من نسخة قديمة.
     */
    var placeChosen: Boolean
        get() = p().getBoolean("place_chosen", false)
        set(value) = p().edit().putBoolean("place_chosen", value).apply()

    /**
     * الودجت مايعرضش وقت صلاة إلا لما المكان والمنطقة يبقوا متحفظين ومتطابقين.
     * إعدادات مستعادة من نسخة قديمة بيكون فيها مكان من غير منطقة — دي بتتحسب غير جاهزة.
     */
    fun widgetPlaceReady(): Boolean {
        // ولا رقم قبل ما المستخدم يختار مدينته بنفسه: «افتح التطبيق مرة واحدة» أصدق من
        // وقت محسوب على مدينة مستعادة أو على منطقة الجهاز.
        if (!placeChosen) return false
        if (!isPlaceConfigured()) return false
        val stored = placeZone
        if (stored.isEmpty()) return false
        val now = runCatching { zone().id }.getOrNull().orEmpty()
        return stored == now
    }

    var city: String
        get() = p().getString(K_CITY, null)
            ?: spOwner?.getString(com.gprayer.app.R.string.city_cairo)
            ?: DEFAULT_CITY
        set(value) = p().edit().putString(K_CITY, value).apply()

    var hasLocation: Boolean
        get() = p().getBoolean(K_HAS_LOCATION, false)
        set(value) = p().edit().putBoolean(K_HAS_LOCATION, value).apply()

    var onboarded: Boolean
        get() = p().getBoolean(K_ONBOARDED, false)
        set(value) = p().edit().putBoolean(K_ONBOARDED, value).apply()

    var firstRunDone: Boolean
        get() = p().getBoolean(K_FIRST_RUN, false)
        set(value) = p().edit().putBoolean(K_FIRST_RUN, value).apply()

    var method: CalcMethod
        get() = CalcMethod.fromKey(p().getString(K_METHOD, null))
        set(value) { p().edit().putString(K_METHOD, value.key).commit() }

    var madhab: AsrMadhab
        get() = AsrMadhab.fromKey(p().getString(K_MADHAB, null))
        set(value) = p().edit().putString(K_MADHAB, value.key).apply()

    var highLat: HighLat
        get() = HighLat.fromKey(p().getString(K_HIGHLAT, null))
        set(value) = p().edit().putString(K_HIGHLAT, value.key).apply()

    /** "ar", "en" or "" for the system language. */
    var language: String
        get() = p().getString(K_LANG, "") ?: ""
        set(value) = p().edit().putString(K_LANG, value).apply()

    /** light / dark / royal — see [AppTheme]. */
    var theme: AppTheme
        get() = AppTheme.fromKey(p().getString(K_THEME, "aqsa"))
        set(value) = p().edit().putString(K_THEME, value.key).apply()

    /** Kept for the widget and the compass, which only care whether it is dark. */
    var nightTheme: Boolean
        get() = theme.night
        set(value) {
            theme = when {
                !value -> AppTheme.WHITE
                theme == AppTheme.WHITE -> AppTheme.DARK
                else -> theme
            }
        }

    var nightWidget: Boolean
        get() = p().getString(K_WIDGET_THEME, null)?.let { it != "light" } ?: nightTheme
        set(value) = p().edit().putString(K_WIDGET_THEME, if (value) "dark" else "light").apply()

    var hijriOffset: Int
        get() = p().getInt(K_HIJRI_OFFSET, 0)
        set(value) = p().edit().putInt(K_HIJRI_OFFSET, value).apply()

    /** المفتاح الرئيسي «كل الإشعارات»: حالته لوحده، ومفعّل من أول تشغيل. */
    var notifMaster: Boolean
        get() = p().getBoolean("notif_master", true)
        set(value) = p().edit().putBoolean("notif_master", value).apply()

    /** اليوم اللي ادمج فيه تنبيه المناسبة مع تنبيه الجمعة/الاثنين — بصيغة yyyy-MM-dd. */
    var foldedWeeklyDay: String
        get() = p().getString("folded_weekly_day", "").orEmpty()
        set(value) = p().edit().putString("folded_weekly_day", value).apply()

    var adhanEnabled: Boolean
        get() = p().getBoolean(K_ADHAN_ENABLED, true)
        set(value) = p().edit().putBoolean(K_ADHAN_ENABLED, value).apply()

    var adhanSound: AdhanSound
        get() = AdhanSound.decode(p().getString(K_ADHAN_SOUND, null))
        set(value) = p().edit().putString(K_ADHAN_SOUND, value.encode()).apply()

    /**
     * The tone that plays when the iqama countdown ends: the iqama call the app ships by
     * default ("call"), one of the two bundled adhans, or "none". Stored in the same encoding
     * AdhanSound uses, so a file picked on the device keeps working too.
     */
    /**
     * مستوى صوت المنبّه اللي كان قبل الأذان — بيتحفظ هنا (مش في الذاكرة بس) عشان لو
     * الخدمة اتقتلت من النظام، المستوى يرجع زي ما كان أول ما الخدمة تشتغل تاني.
     * -1 يعني مفيش تغيير محتاج استرجاع.
     */
    /** آخر مرة المنبهات اتسلّحت فعلاً — الأساس اللي بنحكم بيه إن صلاة «فاتت». */
    var alarmsArmedAt: Long
        get() = p().getLong("alarms_armed_at", 0L)
        set(value) = p().edit().putLong("alarms_armed_at", value).apply()

    /** آخر مساحة محسوبة للتطبيق — بتتحسب في الخلفية وبتتعرض فورًا عند فتح الضبط. */
    var usedSpaceBytes: Long
        get() = p().getLong("used_space_bytes", 0L)
        set(value) = p().edit().putLong("used_space_bytes", value).apply()

    var alarmVolumeBefore: Int
        get() = p().getInt("alarm_volume_before", -1)
        set(value) = p().edit().putInt("alarm_volume_before", value).apply()

    var iqamaTone: String
        get() = p().getString("iqama_tone", "call").orEmpty()
        set(value) = p().edit().putString("iqama_tone", value).apply()

    /** Minutes before the adhan for the optional early reminder; 0 turns it off. */
    /**
     * SPEC: which riwaya the mushaf is read in. Hafs is the default and the only one that was
     * shipped before; shubah is the same 6236 verses in the same order, so nothing else moves.
     */
    /** Which commentary the sheet shows; only bundled sources are ever offered. */
    var tafsirSource: String
        get() = p().getString("tafsir_source", "muyassar").orEmpty()
        set(value) = p().edit().putString("tafsir_source", value).apply()

    /** Which bundled translation the reader sees; the code from the translations index. */
    var translationLanguage: String
        // قرار محمد (٢٨ ديسمبر): مفيش «en» ثابتة. فاضي = لغة الترجمة تتبع لغة الواجهة
        // (TranslationRepository.current بيحلّها)، والمستخدم لو اختار حاجة بنفسه بتتغلب.
        get() = p().getString("translation_language", "").orEmpty()
        set(value) = p().edit().putString("translation_language", value).apply()

    var quranRiwaya: String
        get() = "hafs"
        set(value) = p().edit().putString("quran_riwaya", value.takeIf { it in RIWAYAT } ?: "hafs").apply()

    /** One switch per Islamic occasion; off until the reader asks for it. */
    fun occasionOn(occasion: String): Boolean = p().getBoolean("occasion_$occasion", true)

    fun setOccasion(occasion: String, on: Boolean) {
        p().edit().putBoolean("occasion_$occasion", on).apply()
    }

    /** The three general notifications: a download, an update, a backup. */
    /** The reading size of a library book, in sp. */
    var bookTextScale: Float
        get() = p().getFloat("book_text_scale", 18f)
        set(value) = p().edit().putFloat("book_text_scale", value.coerceIn(14f, 30f)).apply()

    var notifyUpdate: Boolean
        get() = p().getBoolean("notify_update", true)
        set(value) = p().edit().putBoolean("notify_update", value).apply()


    /** إشعار تقدم المصحف: يخزّن اختيار المستخدم (التنبيه نفسه لسه مش مبني). */
    var preAlertMinutes: Int
        // التنبيه قبل الأذان بيشتغل من الأول على ١٠ دقايق: مفتاح موجود ومقفول أسوأ من مفيش.
        // الاختيارات تلاتة بس (مقفول · ٥ · ١٠)؛ أي قيمة قديمة (١٥/٢٠/٣٠) بترجع لأقرب مسموح.
        get() {
            val raw = p().getInt("pre_alert_minutes", 10)
            return if (PRE_ALERT_OPTIONS.contains(raw)) raw else 10
        }
        set(value) = p().edit()
            .putInt("pre_alert_minutes", if (PRE_ALERT_OPTIONS.contains(value)) value else 10)
            .apply()

    /** Silence the phone for a while when a prayer time arrives (needs Do Not Disturb access). */
    var autoSilent: Boolean
        get() = p().getBoolean("auto_silent", false)
        set(value) = p().edit().putBoolean("auto_silent", value).apply()

    /**
     * قرار محمد (١٠:٠٠): المفتاح الرئيسي في الضبط هو اللي بيوقف كل الإشعارات فعلاً.
     * قبل كده كان فيه علمين منفصلين — `notifMaster` في الواجهة و`notificationsEnabled`
     * في المُجدول — والمفتاح الرئيسي ماكانش بيوصل للمُجدول خالص.
     * دلوقتي الاتنين واحد: القراءة بترجع المفتاح الرئيسي، والكتابة بتكتب الاتنين.
     */
    var notificationsEnabled: Boolean
        get() = notifMaster
        set(value) {
            p().edit().putBoolean(K_NOTIFY_ENABLED, value).apply()
            notifMaster = value
        }

    var vibrate: Boolean
        get() = p().getBoolean(K_VIBRATE, true)
        set(value) = p().edit().putBoolean(K_VIBRATE, value).apply()

    fun prayerMode(prayer: Prayer): PrayerMode =
        PrayerMode.fromKey(p().getString("mode_${prayer.key}", null))

    fun setPrayerMode(prayer: Prayer, mode: PrayerMode) {
        p().edit().putString("mode_${prayer.key}", mode.key).apply()
    }

    /** Minutes added to the calculated time, per prayer. */
    fun minuteOffset(prayer: Prayer): Int = p().getInt("offset_${prayer.key}", 0)

    fun setMinuteOffset(prayer: Prayer, minutes: Int) {
        p().edit().putInt("offset_${prayer.key}", minutes.coerceIn(-30, 30)).apply()
    }

    fun notifyFor(prayer: Prayer): Boolean =
        p().getBoolean("notify_${prayer.key}", true)

    fun setNotifyFor(prayer: Prayer, enabled: Boolean) {
        p().edit().putBoolean("notify_${prayer.key}", enabled).apply()
    }

    /**
     * Coloured tajweed rules. Off by default until the colouring has been checked on a real
     * page: a switch that implies a feature nobody has seen render is worse than no switch.
     */
    var tajweed: Boolean
        get() = p().getBoolean(K_TAJWEED, false)
        set(value) = p().edit().putBoolean(K_TAJWEED, value).apply()

    /** 0 means "not chosen yet": the reader derives it from the page width (5.6%). */
    var quranFontSize: Float
        get() = p().getFloat(K_QURAN_SIZE, 0f)
        set(value) = p().edit().putFloat(K_QURAN_SIZE, value).apply()

    /** A one-time data fix that has already run on this install. */
    fun isMigrationDone(key: String): Boolean = p().getBoolean("migration_$key", false)

    fun markMigrationDone(key: String) = p().edit().putBoolean("migration_$key", true).apply()

    /** Where the reader left a book, and which of its index rows they had closed. */
    fun bookPage(key: String): Int = p().getInt("book_page_$key", 1)

    fun setBookPage(key: String, page: Int) = p().edit().putInt("book_page_$key", page).apply()

    fun bookCollapsed(key: String): Set<String> =
        p().getStringSet("book_collapsed_$key", emptySet())?.toSet() ?: emptySet()

    fun setBookCollapsed(key: String, ids: Set<String>) =
        p().edit().putStringSet("book_collapsed_$key", ids).apply()

    var quranBookmarkSurah: Int
        get() = p().getInt(K_QURAN_SURAH, 0)
        set(value) = p().edit().putInt(K_QURAN_SURAH, value).apply()

    var quranBookmarkAyah: Int
        get() = p().getInt(K_QURAN_AYAH, 1)
        set(value) = p().edit().putInt(K_QURAN_AYAH, value).apply()

    /** "geometric" or "ornament". */
    var widgetStyle: String
        get() = p().getString(K_WIDGET_STYLE, "ornament") ?: "ornament"
        set(value) = p().edit().putString(K_WIDGET_STYLE, value).apply()

    /** Optional manual time zone override (IANA id); empty means the device zone. */
    var timeZoneOverride: String
        get() = p().getString(K_TZ_OVERRIDE, "") ?: ""
        set(value) { p().edit().putString(K_TZ_OVERRIDE, value).commit() }

    /**
     * توقيت **المدينة**، مش توقيت الجهاز:
     * ١) التوقيت اللي اتحدد للمدينة نفسها (وقت اختيارها أو تحديد الموقع).
     * ٢) لو مش موجود، بيتحسب من بلد المدينة وإحداثياتها.
     * ٣) توقيت الجهاز آخر حل فقط — ومفيش أي قيمة ثابتة في المسار.
     */
    /**
     * النسخ القديمة كانت بتخزّن منطقة البلد أوتوماتيك (أمريكا → نيويورك) وبتفضل مخزّنة للأبد،
     * فمدينة أمريكية على جهاز -8:00 كانت بتعرض -5:00. القيمة دي بتتشال مرة واحدة، وبعد كده
     * المنطقة بتتحسب من (البلد + خط الطول) كل مرة — فمفيش قيمة بتقدم بعد تغيير المدينة.
     */
    /** للاختبارات: بيمسح علم الهجرة عشان الهجرة تشتغل تاني في نفس العملية. */
    internal fun resetZoneMigrationForTest() {
        p().edit().remove("tz_v2_migrated").commit()
    }

    internal fun clearLegacyZoneOnce() {
        val p = p()
        if (p.getBoolean("tz_v2_migrated", false)) return
        val stored = p.getString(K_TZ_OVERRIDE, "").orEmpty()
        // الهجرة بتشيل القيمة اللي النسخ القديمة كانت بتكتبها **أوتوماتيك** (توقيت الجهاز)،
        // ومابتمسحش اختيار المستخدم: أي قيمة مختلفة عن توقيت الجهاز = اختيار يدوي وبتفضل.
        // ده اللي كان بيخلّي التوقيت اليدوي يضيع لما الهجرة تشتغل تاني في عملية جديدة.
        val auto = runCatching { java.time.ZoneId.systemDefault().id }.getOrNull().orEmpty()
        val clear = stored.isEmpty() || stored == auto
        val editor = p.edit()
        if (clear) editor.putString(K_TZ_OVERRIDE, "")
        editor.putBoolean("tz_v2_migrated", true).commit()
    }

    /**
     * بند ٣٢ (من المراجعة): في آخر مسار (`countryAt`) `zone()` بتفكّ جدول ٤٨ ألف مدينة، وكانت
     * بتتنادى من المين ثريد — يعني أول فتحة بعد الترقية تدفع التمن ده في وش المستخدم.
     * النتيجة بقت محفوظة في الذاكرة بمفتاح من الإعدادات اللي بتغيّرها، فالفك بيحصل مرة.
     */
    @Volatile private var zoneKey: String? = null
    @Volatile private var zoneValue: java.time.ZoneId? = null

    fun zone(): java.time.ZoneId {
        val key = timeZoneOverride + "|" + storedCountry() + "|" + lon
        zoneValue?.let { if (key == zoneKey) return it }
        val resolved = resolveZone()
        zoneKey = key
        zoneValue = resolved
        return resolved
    }

    private fun resolveZone(): java.time.ZoneId {
        val id = timeZoneOverride
        if (id.isNotEmpty()) {
            runCatching { return java.time.ZoneId.of(id) }
        }
        val code = storedCountry()
        if (code.isNotBlank()) {
            runCatching { return TimeZones.zone(code, lon) }
        }
        // لسه مفيش بلد محفوظ (ودجت قبل أول فتح): الساعة تتبع إحداثيات المكان المحفوظة،
        // مش توقيت الجهاز — وإلا مواقيت القاهرة تتعرض بساعة كاليفورنيا (٧:٠١ ص بدل ٥:٠١ م)
        // SPEC (محمد، ٢٩ ديسمبر): مفيش مكان محفوظ = توقيت الجهاز. قبل كده كان بيروح لأقرب
        // مدينة لإحداثيات (٠٫٠) — اللي طلعت أكرا — فالتوقيت يبقى غلط على جهاز جديد.
        val app = spOwner
        if (app != null && hasPlace()) {
            val found = runCatching { CityLookup.countryAt(app, lat, lon) }.getOrNull()
            if (!found.isNullOrBlank()) {
                runCatching { return TimeZones.zone(found, lon) }
            }
        }
        return java.time.ZoneId.systemDefault()
    }

    /** هل المستخدم/الجهاز حفظ مكان فعلًا؟ (الإحداثيات الافتراضية مش مكان). */
    fun hasPlace(): Boolean {
        if (!p().contains(K_LAT) || !p().contains(K_LON)) return false
        // (٠٫٠) مش مكان — دي القيمة الافتراضية لما مفيش مكان معروف، وأقرب مدينة ليها
        // في الجدول أكرا، فكان التوقيت يطلع غلط على جهاز جديد.
        return Math.abs(lat) > 0.0001 || Math.abs(lon) > 0.0001
    }

    /** Changes whenever anything that alters prayer times changes; used to invalidate the year cache. */
    /**
     * SPEC: the launch is instant — the country the coordinates fall in is resolved once, off
     * the main thread, and stored here. Reading it must never open the place table.
     */
    var countryCode: String
        get() = p().getString("country_code", "").orEmpty()
        set(value) { p().edit().putString("country_code", value).commit() }

    /** The coordinates the stored country was resolved for; a move invalidates it. */
    var countryAtLat: Float
        get() = p().getFloat("country_at_lat", Float.NaN)
        set(value) { p().edit().putFloat("country_at_lat", value).commit() }

    var countryAtLon: Float
        get() = p().getFloat("country_at_lon", Float.NaN)
        set(value) { p().edit().putFloat("country_at_lon", value).commit() }

    /** The governorate of the chosen city, kept beside it so the home screen never opens the table. */
    var cityGovernorate: String
        get() = p().getString("city_governorate", "").orEmpty()
        set(value) = p().edit().putString("city_governorate", value).apply()

    var cityGovernorateFor: String
        get() = p().getString("city_governorate_for", "").orEmpty()
        set(value) = p().edit().putString("city_governorate_for", value).apply()

    /** The stored governorate when it belongs to this city; "" when it still has to be looked up. */
    fun storedGovernorate(): String =
        if (cityGovernorateFor.isNotEmpty() && cityGovernorateFor == city) cityGovernorate else ""

    fun storeGovernorate(city: String, governorate: String) {
        this.cityGovernorateFor = city
        this.cityGovernorate = governorate
    }

    /** The country for the current coordinates, or "" when it has not been resolved yet. */
    fun storedCountry(): String {
        val lat = countryAtLat
        val lon = countryAtLon
        if (lat.isNaN() || lon.isNaN()) return ""
        if (Math.abs(lat - Prefs.lat) > 0.25f || Math.abs(lon - Prefs.lon) > 0.25f) return ""
        return countryCode
    }

    fun storeCountry(code: String) {
        countryCode = code
        runCatching { placeZone = TimeZones.zone(code, lon).id }
        countryAtLat = Prefs.lat.toFloat()
        countryAtLon = Prefs.lon.toFloat()
    }

    /** Each kind of reminder can be switched off on its own, beside the master switch. */
    var adhkarRemindersOn: Boolean
        get() = p().getBoolean("adhkar_reminders_on", true)
        set(value) = p().edit().putBoolean("adhkar_reminders_on", value).apply()

    // ---- مفتاح ووقت لكل تنبيه على حدة (شاشة التنبيهات) ----

    /** مفتاح التنبيه، وافتراضيه زي ما كان قبل كده (بيقرأ المفتاح الجماعي). */
    fun reminderOn(kind: Int, fallback: Boolean): Boolean =
        p().getBoolean("reminder_on_$kind", fallback)


    /** الوقت اللي اختاره المستخدم (ساعة، دقيقة)، أو null لو لسه ما اختارش. */
    fun reminderTimeOrNull(kind: Int): Pair<Int, Int>? {
        val hour = p().getInt("reminder_hour_$kind", -1)
        if (hour < 0) return null
        return hour to p().getInt("reminder_minute_$kind", 0)
    }

    fun setReminderTime(kind: Int, hour: Int, minute: Int) {
        p().edit()
            .putInt("reminder_hour_$kind", hour)
            .putInt("reminder_minute_$kind", minute)
            .apply()
    }

    /** الوقت المعروض: اختيار المستخدم، وإلا الافتراضي. */

    var khatmaReminderOn: Boolean
        get() = p().getBoolean("khatma_reminder_on", true)
        set(value) = p().edit().putBoolean("khatma_reminder_on", value).apply()

    /** True when the page itself reads in the chosen translation instead of the Arabic. */
    var translationPrimary: Boolean
        get() = p().getBoolean("translation_primary", false)
        set(value) = p().edit().putBoolean("translation_primary", value).apply()

    /** How far the first run got, so closing the app mid-way resumes at the same step. */
    var onboardingStep: Int
        get() = p().getInt("onboarding_step", 0)
        set(value) = p().edit().putInt("onboarding_step", value).apply()

    /** "system", "day" or "night" — the look the reader picked. */
    var themeMode: String
        get() = p().getString("theme_mode", "system").orEmpty()
        set(value) = p().edit().putString("theme_mode", value).apply()

    fun calculationSignature(): String {
        val tz = zone().id
        val offsets = Prayer.all.joinToString(",") { "${it.key}=${minuteOffset(it)}" }
        return "$lat|$lon|${method.key}|${madhab.key}|${highLat.key}|$tz|$timeZoneOverride|$offsets|${storedCountry()}"
    }

    var tasbihCount: Int
        get() = p().getInt("tasbih_count", 0)
        set(value) = p().edit().putInt("tasbih_count", value).apply()

    var tasbihTarget: Int
        get() = p().getInt("tasbih_target", 33)
        set(value) = p().edit().putInt("tasbih_target", value).apply()

    /** The daily ward: one quiet reminder at the hour the reader picks, off until asked for. */
    /** «صليت؟» بعد كل فريضة، وبعد كام دقيقة. */
    var prayedReminderOn: Boolean
        get() = p().getBoolean("prayed_reminder_on", false)
        set(value) = p().edit().putBoolean("prayed_reminder_on", value).apply()

    /** دقايق «صليت؟» بعد الأذان — نفس الرقم اللي في شاشة التنبيهات، والجدولة بتقراه. */
    var prayedMinutes: Int
        get() = p().getInt("prayed_minutes", 20)
        set(value) = p().edit().putInt("prayed_minutes", value.coerceIn(5, 180)).apply()

    /** تذكير الأيام البيض ١٣/١٤/١٥: ليلة اليوم وصباحه. */
    var whiteDaysReminderOn: Boolean
        get() = p().getBoolean("white_days_reminder_on", false)
        set(value) = p().edit().putBoolean("white_days_reminder_on", value).apply()

    /** صوت الإقامة: مفتاح مستقل عن صوت الأذان — «default» = قد قامت الصلاة. */
    var iqamaSound: String
        get() = p().getString("iqama_sound", "default") ?: "default"
        set(value) = p().edit().putString("iqama_sound", value).apply()

    /** تذكير وقت الجمعة والاثنين والخميس: مفتاح ووقت لكل واحد. */
    /** بند ٣٩ (3.0.0): الافتراضي مقفول لكل التذكيرات ما عدا أذكار الصباح والمساء. */
    var fridayReminderOn: Boolean
        get() = p().getBoolean("friday_reminder_on", false)
        set(value) = p().edit().putBoolean("friday_reminder_on", value).apply()

    var fridayReminderHour: Int
        get() = p().getInt("friday_reminder_hour", 10)
        set(value) = p().edit().putInt("friday_reminder_hour", value.coerceIn(0, 23)).apply()

    var fridayReminderMinute: Int
        get() = p().getInt("friday_reminder_minute", 0)
        set(value) = p().edit().putInt("friday_reminder_minute", value.coerceIn(0, 59)).apply()

    var mondayThursdayOn: Boolean
        get() = p().getBoolean("monday_thursday_on", false)
        set(value) = p().edit().putBoolean("monday_thursday_on", value).apply()

    var wardReminderOn: Boolean
        get() = p().getBoolean("ward_reminder_on", false)
        set(value) = p().edit().putBoolean("ward_reminder_on", value).apply()

    var wardReminderHour: Int
        get() = p().getInt("ward_reminder_hour", 20)
        set(value) = p().edit().putInt("ward_reminder_hour", value.coerceIn(0, 23)).apply()

    var wardReminderMinute: Int
        get() = p().getInt("ward_reminder_minute", 0)
        set(value) = p().edit().putInt("ward_reminder_minute", value.coerceIn(0, 59)).apply()

    /** A reminder for the adhkar after each prayer, some minutes after the adhan. */
    var adhkarAfterPrayer: Boolean
        get() = p().getBoolean("adhkar_after_prayer", false)
        set(value) = p().edit().putBoolean("adhkar_after_prayer", value).apply()

    /** Half an hour after the adhan, as the reader asked: the adhkar are for after the prayer. */
    /** دقايق بعد الإقامة لتذكير الأذكار: المستخدم يختار من ٥ إلى ٦٠، والافتراضي ٢٥. */
    var adhkarAfterMinutes: Int
        get() = p().getInt("adhkar_after_minutes", 25).coerceIn(5, 60)
        set(value) = p().edit().putInt("adhkar_after_minutes", value.coerceIn(5, 60)).apply()

    /** The adhkar chapter the tasbih counts, or 0 for the plain count. */
    var tasbihChapter: Int
        get() = p().getInt("tasbih_chapter", 0)
        set(value) = p().edit().putInt("tasbih_chapter", value).apply()

    /** Where in that chapter the tasbih stands: each dhikr is counted on its own turn. */
    /**
     * بند ٣٣ (من المراجعة): اسم المحافظة كان بيتجاب من `Geocoder` **على المين ثريد** في كل
     * رسم لشاشة الإعدادات — نداء ممكن ياخد ثانية أو يرمي استثناء على أجهزة معطّلة. بنخزّن
     * النتيجة مع الإحداثيات اللي اتحسبت عليها، فمفيش نداء إلا لما المكان يتغيّر.
     */
    var regionCache: String
        get() = p().getString("region_cache", "").orEmpty()
        set(value) = p().edit().putString("region_cache", value).apply()

    var tasbihIndex: Int
        get() = p().getInt("tasbih_index", 0)
        set(value) = p().edit().putInt("tasbih_index", value).apply()

    /**
     * بند ٣٨ (من المراجعة): الفهرس كان مشترك بين المجموعات، فلو المستخدم واقف على الذكر ٥ في
     * الصباح وفتح المساء يبدأ من الذكر ٥ هناك كمان. لكل مجموعة فهرسها المستقل.
     */
    fun tasbihIndexIn(group: Int): Int = p().getInt("tasbih_index_$group", 0)

    fun setTasbihIndexIn(group: Int, index: Int) {
        p().edit().putInt("tasbih_index_$group", index).apply()
    }

    /** The bead the chain stands on, 0..33: what the reader sees when they come back. */
    var tasbihBead: Int
        get() = p().getInt("tasbih_bead", 0)
        set(value) = p().edit().putInt("tasbih_bead", value).apply()

    /** The round being counted, from 1. */
    var tasbihRound: Int
        get() = p().getInt("tasbih_round", 1)
        set(value) = p().edit().putInt("tasbih_round", value).apply()

    /** Which dhikr is written inside the circle, an index into the five. */
    /** Which set the tasbih is walking: 0 random, 1 morning, 2 evening. */
    var tasbihGroup: Int
        get() = p().getInt("tasbih_group", 0)
        set(value) = p().edit().putInt("tasbih_group", value).apply()

    /** Where in the random set the reader stands, so the same one does not come back first. */
    var tasbihRandomIndex: Int
        get() = p().getInt("tasbih_random_index", 0)
        set(value) = p().edit().putInt("tasbih_random_index", value).apply()

    /** The day the set was finished, so «خلصت ورد النهارده» comes back tomorrow, not today. */
    var tasbihDoneDate: String
        get() = p().getString("tasbih_done_date", "").orEmpty()
        set(value) = p().edit().putString("tasbih_done_date", value).apply()

    var tasbihDhikr: Int
        get() = p().getInt("tasbih_dhikr", 0)
        set(value) = p().edit().putInt("tasbih_dhikr", value).apply()

    /** Khatma plan: start day (epoch), length in days, pages finished. */
    var khatmaStart: Long
        get() = p().getLong("khatma_start", 0L)
        set(value) = p().edit().putLong("khatma_start", value).apply()

    var khatmaDays: Int
        get() = p().getInt("khatma_days", 30)
        set(value) = p().edit().putInt("khatma_days", value).apply()

    var khatmaPagesDone: Int
        get() = p().getInt("khatma_pages_done", 0)
        set(value) = p().edit().putInt("khatma_pages_done", value).apply()

    var khatmaReminderHour: Int
        get() = p().getInt("khatma_hour", 16).coerceIn(0, 23)
        set(value) = p().edit().putInt("khatma_hour", value.coerceIn(0, 23)).apply()

    /** Page view on/off, and the page the reader last stopped at. */
    var quranPageMode: Boolean
        get() = p().getBoolean("quran_page_mode", true)
        set(value) = p().edit().putBoolean("quran_page_mode", value).apply()

    /** Show the printed page artwork instead of re-flowing the text. */
    /** SPEC: reader v19 — how the page is set: fill by default, or a size of the reader's own. */
    /**
     * SPEC: "large" is not a zoomed mushaf page - it is a reading mode of its own: the verses in
     * order, big type, ordinary scrolling, and a tap on a verse opens its actions.
     */
    var quranLargeReading: Boolean
        get() = p().getBoolean("quran_large_reading", false)
        set(value) = p().edit().putBoolean("quran_large_reading", value).apply()

    /** The type size of the large reading mode, in sp - the system's own font size scales it. */
    var quranLargeSize: Int
        get() = p().getInt("quran_large_size", 26).coerceIn(20, 44)
        set(value) = p().edit().putInt("quran_large_size", value.coerceIn(20, 44)).apply()

    /** Whether the reader chose the large mode's size, or the screen still sets it. */
    var quranLargeSizeSet: Boolean
        get() = p().getBoolean("quran_large_size_set", false)
        set(value) = p().edit().putBoolean("quran_large_size_set", value).apply()

    var quranTextScale: Float
        get() = p().getFloat("quran_text_scale", 1f).coerceIn(0.8f, 1.3f)
        set(value) = p().edit().putFloat("quran_text_scale", value.coerceIn(0.8f, 1.3f)).apply()

    /** "scheherazade" (the default) or "amiri" for the mushaf page. */
    var quranFontFamily: String
        get() = p().getString("quran_font_family", "scheherazade") ?: "scheherazade"
        set(value) = p().edit().putString("quran_font_family", value).apply()

    /** SPEC: the recitation bar belongs to the recitation - it is not part of the resting page. */
    var quranShowRecitationBar: Boolean
        get() = p().getBoolean("quran_show_recitation_bar", false)
        set(value) = p().edit().putBoolean("quran_show_recitation_bar", value).apply()

    /** The reader's screen rotation: true keeps the page upright whatever the device does. */
    var quranRotationLocked: Boolean
        get() = p().getBoolean("quran_rotation_locked", false)
        set(value) = p().edit().putBoolean("quran_rotation_locked", value).apply()

    /** The motions the reader can quiet one by one. */
    var motionPulse: Boolean
        get() = p().getBoolean("motion_pulse", true)
        set(value) = p().edit().putBoolean("motion_pulse", value).apply()

    var motionSheet: Boolean
        get() = p().getBoolean("motion_sheet", true)
        set(value) = p().edit().putBoolean("motion_sheet", value).apply()

    /** The loupe: a long press magnifies the page instead of selecting a verse. */
    var loupe: Boolean
        get() = p().getBoolean("reader_loupe", false)
        set(value) = p().edit().putBoolean("reader_loupe", value).apply()

    /** The five magnification steps the reader can choose between. */
    val LOUPE_ZOOMS = floatArrayOf(1f, 1.5f, 2f, 2.5f, 3f)

    /**
     * SPEC: the loupe's magnification, one of the five steps, remembered between readings.
     * 2x is the default the reader already knew.
     */
    var loupeZoom: Float
        get() = p().getFloat("reader_loupe_zoom", 2f).coerceIn(LOUPE_ZOOMS.first(), LOUPE_ZOOMS.last())
        set(value) = p().edit().putFloat("reader_loupe_zoom", value).apply()

    /** One switch that quiets every animation in the reader. */
    var reduceMotion: Boolean
        get() = p().getBoolean("reduce_motion", false)
        set(value) = p().edit().putBoolean("reduce_motion", value).apply()

    /**
     * SPEC (محمد، ٢٩ ديسمبر): التمرير التلقائي ٥ سرعات بالثواني للصفحة: ٩٠ / ٧٥ / ٦٠ / ٤٥ / ٣٠،
     * والافتراضي ٦٠ (الدرجة ٣). مخزّنة **لكل وضع لوحده**: النصي هنا، والصور في mushafScrollSpeed.
     */
    var quranAutoScroll: Int
        get() {
            val prefs = p()
            if (prefs.contains("quran_auto_scroll_v2")) {
                return prefs.getInt("quran_auto_scroll_v2", 1).coerceIn(1, 4)
            }
            // هجرة من الخمس سرعات القديمة (٩٠/٧٥/٦٠/٤٥/٣٠) لأقرب واحدة من الأربعة الجديدة
            val old = prefs.getInt("quran_auto_scroll_seconds", 3)
            val oldSeconds = intArrayOf(90, 75, 60, 45, 30)[old.coerceIn(1, 5) - 1]
            val level = nearestAutoScrollLevel(oldSeconds)
            prefs.edit().putInt("quran_auto_scroll_v2", level).apply()
            return level
        }
        set(value) = p().edit().putInt("quran_auto_scroll_v2", value.coerceIn(1, 4)).apply()

    /** ثواني الصفحة الواحدة في الوضع النصي. */
    val quranAutoScrollSeconds: Int
        get() = AUTO_SCROLL_SECONDS[quranAutoScroll - 1]

    /** SPEC: reader v19 — continuous scroll instead of turning pages. */
    var quranContinuous: Boolean
        get() = p().getBoolean("quran_continuous", false)
        set(value) = p().edit().putBoolean("quran_continuous", value).apply()

    /** Two facing pages when the phone is held sideways, like an open mushaf. */
    var quranTwoPage: Boolean
        get() = p().getBoolean("quran_two_page", true)
        set(value) = p().edit().putBoolean("quran_two_page", value).apply()

    /** Minutes between the adhan and the iqama: the reader picks 10 to 25, fifteen by default. */
    var iqamaMinutes: Int
        get() = p().getInt("iqama_minutes", 15).coerceIn(10, 25)
        set(value) = p().edit().putInt("iqama_minutes", value.coerceIn(10, 25)).apply()

    /**
     * SPEC (محمد): الإقامة مدة لكل صلاة، مش مؤقت واحد. الافتراضي بالعُرف: الفجر ٢٠،
     * الظهر ١٥، العصر ١٥، المغرب ١٠ (٥ في رمضان)، العشاء ١٥.
     */
    fun iqamaFor(prayerIndex: Int): Int {
        val key = when (prayerIndex) {
            0 -> "fajr"; 1 -> "dhuhr"; 2 -> "asr"; 3 -> "maghrib"; else -> "isha"
        }
        val fallback = when (prayerIndex) {
            0 -> 20
            3 -> if (isRamadan()) 5 else 10
            else -> 15
        }
        return p().getInt("iqama_" + key, fallback).coerceIn(0, 40)
    }

    fun setIqamaFor(prayerIndex: Int, minutes: Int) {
        val key = when (prayerIndex) {
            0 -> "fajr"; 1 -> "dhuhr"; 2 -> "asr"; 3 -> "maghrib"; else -> "isha"
        }
        p().edit().putInt("iqama_" + key, minutes.coerceIn(0, 40)).apply()
    }

    /** هل النهارده في رمضان؟ بيتحسب من التاريخ الهجري، من غير إعداد للمستخدم. */
    fun isRamadan(): Boolean = runCatching {
        val today = java.time.LocalDate.now(java.time.ZoneId.of(zone().id))
        com.gprayer.app.core.HijriTable.toHijri(today).second == 9
    }.getOrDefault(false)

    /** وقت تذكير أذكار الصباح: ساعة ودقيقة يختارهم المستخدم. */
    var adhkarMorningHour: Int
        get() = p().getInt("adhkar_morning_hour", 6)
        set(value) = p().edit().putInt("adhkar_morning_hour", value.coerceIn(0, 23)).apply()

    var adhkarMorningMinute: Int
        get() = p().getInt("adhkar_morning_minute", 0)
        set(value) = p().edit().putInt("adhkar_morning_minute", value.coerceIn(0, 59)).apply()

    var adhkarEveningHour: Int
        get() = p().getInt("adhkar_evening_hour", 18)
        set(value) = p().edit().putInt("adhkar_evening_hour", value.coerceIn(0, 23)).apply()

    var adhkarEveningMinute: Int
        get() = p().getInt("adhkar_evening_minute", 0)
        set(value) = p().edit().putInt("adhkar_evening_minute", value.coerceIn(0, 59)).apply()

    /** دقيقة تذكير الختمة (الساعة موجودة أصلاً). */
    var khatmaReminderMinute: Int
        get() = p().getInt("khatma_reminder_minute", 30).coerceIn(0, 59)
        set(value) = p().edit().putInt("khatma_reminder_minute", value.coerceIn(0, 59)).apply()

    var iqamaEndAt: Long
        get() = p().getLong("iqama_end_at", 0L)
        set(value) = p().edit().putLong("iqama_end_at", value).apply()

    /** Which reciter the reader plays; the audio source lives in QuranAudio. */
    var quranReciter: String
        // SPEC (محمد): «لا العجمي مش العفاسي» — the reader opens on al-Ajmi
        get() = p().getString("quran_reciter", "ahmad-ajmi") ?: "ahmad-ajmi"
        set(value) = p().edit().putString("quran_reciter", value).apply()

    var mushafDarkPage: Boolean
        get() = p().getBoolean("mushaf_dark_page", false)
        set(value) = p().edit().putBoolean("mushaf_dark_page", value).apply()

    /** The page the reader chose to carry on from, and the surah it belongs to. */
    var continuePage: Int
        get() {
            // هجرة مرة واحدة: باج التمرير التلقائي في 1.1.3 كتب ٦٠٤ في الموضع المحفوظ،
            // والقارئ بقى يفتح على الإخلاص كل مرة. المفتاح الجديد بيبدأ نضيف.
            if (!p().getBoolean("reading_pos_v2", false)) {
                p().edit()
                    .putInt("continue_page", 0)
                    .putBoolean("reading_pos_v2", true)
                    .apply()
                return 0
            }
            val saved = p().getInt("continue_page", 0)
            return if (saved in 1..604) saved else 0
        }
        // الكتابة بتقفل الهجرة كمان: من غير كده أي قيمة بتتكتب قبل أول قراءة كانت
        // بتتمسح في القراءة اللي بعدها (الصفحة المحفوظة ترجع صفر — عيب ٣٠ ديسمبر)
        set(value) = p().edit()
            .putInt("continue_page", value.coerceIn(0, 604))
            .putBoolean("reading_pos_v2", true)
            .apply()

    /** الآية اللي وقف عندها المستخدم جوه [continueSurah] — عشان التشغيل يكمّل من مكانه. */
    var continueAyah: Int
        get() = p().getInt("continue_ayah", 0)
        set(value) = p().edit().putInt("continue_ayah", value.coerceIn(0, 286)).apply()

    /**
     * وضع التمرير التلقائي: 0 مقفول، 1 تمرير رأسي مستمر، 2 تقليب صفحات بمدة.
     * SPEC: خمس سرعات رأسية وأربع مدد للتقليب (٥/١٠/٢٠/٣٠ ثانية).
     */
    var mushafScrollMode: Int
        get() {
            val prefs = p()
            // المستويات القديمة كانت ١=بطيء ٢=متوسط ٣=سريع، والجديدة خمس سرعات
            // (١ أبطأ … ٥ أسرع)، فنفس الإحساس بيبقى في ٣/٤/٥ مش ١/٢/٣.
            val old = prefs.getInt("mushaf_auto_turn", 0)
            // هجرة السرعة مستقلة عن هجرة الوضع: مستخدم عنده mushaf_scroll_mode محفوظ من
            // نسخة أقدم (أو غيّر الوضع بنفسه) لسه محتاج سرعته القديمة تتحوّل — كانت بتتفوّت.
            if (!prefs.contains("mushaf_scroll_speed") && old in 1..5) {
                val mapped = when (old) { 1 -> 3; 2 -> 4; 3 -> 5; else -> old }
                prefs.edit().putInt("mushaf_scroll_speed", mapped).apply()
            }
            if (!prefs.contains("mushaf_scroll_mode") && old in 1..5) {
                prefs.edit().putInt("mushaf_scroll_mode", 1).apply()
                return 1
            }
            return prefs.getInt("mushaf_scroll_mode", 0).coerceIn(0, 2)
        }
        set(value) = p().edit().putInt("mushaf_scroll_mode", value.coerceIn(0, 2)).apply()

    /** سرعة التمرير الرأسي ١..٥ (١ أبطأ، ٥ أسرع) — الافتراضي ٣. */
    var mushafScrollSpeed: Int
        get() {
            val prefs = p()
            if (prefs.contains("mushaf_scroll_speed_v2")) {
                return prefs.getInt("mushaf_scroll_speed_v2", 1).coerceIn(1, 4)
            }
            val old = prefs.getInt("mushaf_scroll_speed", 3)
            val oldSeconds = intArrayOf(90, 75, 60, 45, 30)[old.coerceIn(1, 5) - 1]
            val level = nearestAutoScrollLevel(oldSeconds)
            prefs.edit().putInt("mushaf_scroll_speed_v2", level).apply()
            return level
        }
        set(value) = p().edit().putInt("mushaf_scroll_speed_v2", value.coerceIn(1, 4)).apply()

    /** ثواني الصفحة في وضع الصور. */
    val mushafScrollSeconds: Int
        get() = AUTO_SCROLL_SECONDS[mushafScrollSpeed - 1]

    /** مدة تقليب الصفحة في الوضع الأفقي بالثواني: ٥ أو ١٠ أو ٢٠ أو ٣٠. */
    var mushafFlipSeconds: Int
        get() = p().getInt("mushaf_flip_seconds", 10)
            .let { if (it == 5 || it == 10 || it == 20 || it == 30) it else 10 }
        set(value) = p().edit()
            .putInt("mushaf_flip_seconds", if (value == 5 || value == 10 || value == 20 || value == 30) value else 10)
            .apply()

    /** توافق قديم: الكود اللي لسه بيسأل عن مستوى التمرير القديم (0..3). */
    var mushafAutoTurn: Int
        get() = if (mushafScrollMode == 1) mushafScrollSpeed else 0
        set(value) {
            if (value <= 0) {
                mushafScrollMode = 0
            } else {
                mushafScrollMode = 1
                mushafScrollSpeed = value
            }
        }

    /** الثيم اللي المستخدم اختاره آخر مرة ينزّل بيه صفحات المصحف. */
    var mushafDownloadNight: Boolean
        get() = p().getBoolean("mushaf_download_night", false)
        set(value) = p().edit().putBoolean("mushaf_download_night", value).apply()

    /** وضع القراءة: false = صفحات المصحف المصورة، true = المصحف المكتوب. */
    var mushafTextMode: Boolean
        get() = p().getBoolean("mushaf_text_mode", false)
        set(value) = p().edit().putBoolean("mushaf_text_mode", value).apply()

    /** التلاوة تكمل للسورة اللي بعدها لما السورة تخلص. */
    var mushafContinuous: Boolean
        get() = p().getBoolean("mushaf_continuous", true)
        set(value) = p().edit().putBoolean("mushaf_continuous", value).apply()

    /** الوقوف عند نهاية الآية اللي بتتقرأ بدل ما التلاوة تكمل. */
    var mushafStopAtAyah: Boolean
        get() = p().getBoolean("mushaf_stop_at_ayah", false)
        set(value) = p().edit().putBoolean("mushaf_stop_at_ayah", value).apply()

    /** كم مرة تتكرر الآية في التلاوة: 0 بدون، 1 مرتين، 2 ثلاث، 3 خمس، 4 السورة كلها. */
    var mushafRepeat: Int
        get() = p().getInt("mushaf_repeat", 0)
        set(value) = p().edit().putInt("mushaf_repeat", value).apply()

    /** ورقة القارئ ليلًا: 0 فحمي، 1 أسود مزرق، 2 بني غامق. */
    var mushafNightPaper: Int
        get() = p().getInt("mushaf_night_paper", 0)
        set(value) = p().edit().putInt("mushaf_night_paper", value).apply()

    /** ورقة القارئ نهارًا: 0 كريمي دافئ، 1 أبيض نضيف، 2 كريمي أغمق. */
    var mushafPaper: Int
        get() = p().getInt("mushaf_paper", 0)
        set(value) = p().edit().putInt("mushaf_paper", value).apply()

    /** القارئ: false = المصحف المصوّر، true = النص بالترجمة بلغة المستخدم. */
    var mushafMineLanguage: Boolean
        get() = p().getBoolean("mushaf_mine_language", false)
        set(value) = p().edit().putBoolean("mushaf_mine_language", value).apply()

    var continueSurah: Int
        get() = p().getInt("continue_surah", 1)
        set(value) = p().edit().putInt("continue_surah", value).apply()

    /** The name of the adhan file the user picked, kept so settings can show it. */
    var adhanDeviceName: String
        get() = p().getString("adhan_device_name", "").orEmpty()
        set(value) = p().edit().putString("adhan_device_name", value).apply()

    var continueTime: Long
        get() = p().getLong("continue_time", 0L)
        set(value) = p().edit().putLong("continue_time", value).apply()

    /** Where the reader left the tafsir book. */
    var tafsirSurah: Int
        get() = p().getInt("tafsir_surah", 0)
        set(value) = p().edit().putInt("tafsir_surah", value).apply()

    var tafsirPosition: Int
        get() = p().getInt("tafsir_position", 0)
        set(value) = p().edit().putInt("tafsir_position", value).apply()

    var quranLastPage: Int
        get() = p().getInt("quran_last_page", 1)
        set(value) = p().edit().putInt("quran_last_page", value).apply()

    var ratingStars: Int
        get() = p().getInt("rating_stars", 0)
        set(value) = p().edit().putInt("rating_stars", value).apply()

    var ratingComment: String
        get() = p().getString("rating_comment", "") ?: ""
        set(value) = p().edit().putString("rating_comment", value).apply()

    var updateCheckedAt: Long
        get() = p().getLong("update_checked_at", 0L)
        set(value) = p().edit().putLong("update_checked_at", value).apply()

    var lastInstallStatus: Int
        get() = p().getInt("last_install_status", -1)
        set(value) = p().edit().putInt("last_install_status", value).apply()

    var updateVersionCode: Int
        get() = p().getInt("update_version_code", 0)
        set(value) = p().edit().putInt("update_version_code", value).apply()

    var updateVersionName: String
        get() = p().getString("update_version_name", "") ?: ""
        set(value) = p().edit().putString("update_version_name", value).apply()

    /** The release the reader hid the notice for; a newer release shows again. */
    var updateDismissedCode: Int
        get() = p().getInt("update_dismissed_code", 0)
        set(value) = p().edit().putInt("update_dismissed_code", value).apply()

    var updateUrl: String
        get() = p().getString("update_url", "") ?: ""
        set(value) = p().edit().putString("update_url", value).apply()

    var dailyEnabled: Boolean
        get() = p().getBoolean("daily_enabled", false)
        set(value) = p().edit().putBoolean("daily_enabled", value).apply()

    var dailyKind: Int
        get() = p().getInt("daily_kind", 0)
        set(value) = p().edit().putInt("daily_kind", value).apply()

    var dailyHour: Int
        get() = p().getInt("daily_hour", 8)
        set(value) = p().edit().putInt("daily_hour", value).apply()

    /**
     * حجم خط التطبيق — ثلاث درجات بس (بند ٦ في خطة 3.0.0): ٠٫٩ · ١ · ١٫١٥.
     * أي قيمة قديمة (كانت ٠٫٨٥–١٫٤) بتتقرب لأقرب درجة عند القراءة والكتابة، فمفيش مقاس رابع.
     */
    var fontScale: Float
        get() = TextLevel.of(p().getFloat("font_scale", 1f)).scale
        set(value) = p().edit().putFloat("font_scale", TextLevel.of(value).scale).apply()

    /** Follow the system's dark mode instead of the fixed theme. */
    var autoNight: Boolean
        get() = p().getBoolean("auto_night", false)
        set(value) = p().edit().putBoolean("auto_night", value).apply()

    /** The clock on every screen: 12 hours with ص/م by default, 24 hours when the reader asks. */
    var use24Hour: Boolean
        get() = p().getBoolean("use_24_hour", false)
        set(value) = p().edit().putBoolean("use_24_hour", value).apply()

    /** English translation under each ayah in the reader. */
    var translationOn: Boolean
        get() = p().getBoolean("translation_on", false)
        set(value) = p().edit().putBoolean("translation_on", value).apply()

    fun cache(): SharedPreferences = p()
}
