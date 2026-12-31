package com.gprayer.app.core

import android.content.Context
import com.batoulapps.adhan.CalculationParameters
import com.batoulapps.adhan.Coordinates
import com.batoulapps.adhan.PrayerTimes
import com.batoulapps.adhan.data.DateComponents
import java.time.Duration
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.ZonedDateTime
import java.time.chrono.HijrahDate
import java.util.Date
import java.util.TimeZone

/** Prayer times for one Gregorian day, in the user's time zone. */
data class DayTimes(
    val date: LocalDate,
    val times: Map<Prayer, ZonedDateTime>,
    /** Times the sun never reaches that day: polar day or polar night. */
    val missing: Set<Prayer> = emptySet()
) {
    /** A missing prayer (high latitudes) is never a crash: it falls back to the day's Fajr. */
    fun at(prayer: Prayer): ZonedDateTime = times[prayer] ?: times[Prayer.FAJR] ?: ZonedDateTime.now()

    /** Null instead of an exception where the day has no such time at all. */
    fun atOrNull(prayer: Prayer): ZonedDateTime? = times[prayer]

}

/** The next prayer and the one it follows, which is what the progress ring measures. */
data class NextInfo(
    val prayer: Prayer,
    val at: ZonedDateTime,
    val previous: Prayer,
    val previousAt: ZonedDateTime
) {
    fun progressAt(now: ZonedDateTime): Float {
        val total = Duration.between(previousAt, at).seconds.toDouble()
        if (total <= 0.0) return 0f
        val done = Duration.between(previousAt, now).seconds.toDouble()
        return (done / total).coerceIn(0.0, 1.0).toFloat()
    }

    fun remainingAt(now: ZonedDateTime): Duration {
        val d = Duration.between(now, at)
        return if (d.isNegative) Duration.ZERO else d
    }
}

/**
 * Computes prayer times with the Adhan library (MIT) and keeps a year of them
 * on the device so the app and the widget work with no network at all.
 */
object TimesRepository {

    private const val CACHE_PREFIX = "year_cache_"

    /** Set once at startup; the country table lives in the assets, so it needs a context. */
    @Volatile private var appContext: Context? = null

    fun attach(context: Context) {
        appContext = context.applicationContext
    }

    private val memory = HashMap<LocalDate, DayTimes>()
    @Volatile private var memorySignature: String = ""

    private fun ensureMemorySignature() {
        val sig = Prefs.calculationSignature()
        if (sig != memorySignature) {
            synchronized(memory) { memory.clear() }
            memorySignature = sig
        }
    }

    /** Drops the in-memory day cache; the stored year cache is keyed by the settings signature. */
    /**
     * SPEC: the launch is instant — the country comes from what was resolved earlier, never
     * from opening the place table here. [resolveCountry] does that work off the main thread.
     */
    private fun countryCode(): String? = Prefs.storedCountry().takeIf { it.isNotBlank() }

    /** Resolves the country for the current coordinates and stores it. Never on the main thread. */
    fun resolveCountry(context: Context) {
        val code = CityLookup.countryAt(context, Prefs.lat, Prefs.lon) ?: return
        if (code == Prefs.storedCountry()) return
        Prefs.storeCountry(code)
        resetCache()
    }

    fun resetCache() {
        synchronized(memory) { memory.clear() }
        memorySignature = ""
    }

    /**
     * بند ١١ (مراجعة ٣١ ديسمبر): الشاشة كانت بتعرض Prefs.method بينما الحساب بيمشي
     * بميثود البلد. دي الميثود الفعلية، وهي اللي الشاشة لازم تعرضها.
     */
    fun effectiveMethod(): CalcMethod {
        val context = appContext ?: return Prefs.method
        val country = if (Prefs.methodPickedByHand) null else countryCode()
        val row = CountryMethods.row(context, country) ?: return Prefs.method
        return CalcMethod.fromKey(row.method)
    }

    fun params(): CalculationParameters {
        // SPEC: the country's own published method comes first; the user's choice stands
        // when they picked one by hand.
        val context = appContext
        val country = if (Prefs.methodPickedByHand || context == null) null else countryCode()
        val p = (if (context != null) CountryMethods.parameters(context, country) else null)
            ?: Prefs.method.parameters()
        p.madhab = Prefs.madhab.adhan()
        p.highLatitudeRule = Prefs.highLat.adhan()
        return p
    }

    /**
     * Adhan converts its solar times through the JVM default time zone, so the
     * computation is pinned to the requested zone for the duration of the call.
     */
    @Synchronized
    private fun compute(date: LocalDate, zone: ZoneId): DayTimes = computeMany(listOf(date), zone).first()

    /**
     * بند ١٠ (مراجعة ٣١ ديسمبر): كان فيه `TimeZone.setDefault` حوالين الحساب كله — قلبة في
     * توقيت العملية، وأي ثريد تاني بيقرا الوقت في النافذة دي يشوف توقيت غلط.
     *
     * اتأكدت من مكتبة adhan 1.2.1 (jar في كاش Gradle) إنها مش بتعتمد على التوقيت الافتراضي
     * خالص: DateComponents(year, month, day) بيخزّن أرقام، وكل Calendar جوه PrayerTimes و
     * CalendarUtil بيتعمل بـ`GregorianCalendar.getInstance(TimeZone.getTimeZone("UTC"))`،
     * ومفيش أي `TimeZone.getDefault` في الـjar كله. التحويل لتوقيت المكان بيحصل عندنا في
     * toZoned(at, zone) بتوقيت صريح. فالنافذة اتشالت والحساب بقى UTC نضيف.
     */
    @Synchronized
    private fun computeMany(dates: List<LocalDate>, zone: ZoneId): List<DayTimes> =
        dates.map { computeLocked(it, zone) }

    private fun computeLocked(date: LocalDate, zone: ZoneId): DayTimes {
        run {
            val coordinates = Coordinates(Prefs.lat, Prefs.lon)
            val components = DateComponents(date.year, date.monthValue, date.dayOfMonth)
            val times = PrayerTimes(coordinates, components, params())
            val map = HashMap<Prayer, ZonedDateTime>(6)
            val missing = HashSet<Prayer>(2)
            // Above the polar circles a time can be absent, not merely late: the day has no
            // such sun position. It is recorded as missing instead of being invented.
            val raw = mapOf(
                Prayer.FAJR to times.fajr,
                Prayer.SUNRISE to times.sunrise,
                Prayer.DHUHR to times.dhuhr,
                Prayer.ASR to times.asr,
                Prayer.MAGHRIB to times.maghrib,
                Prayer.ISHA to times.isha
            )
            for ((prayer, at) in raw) {
                if (at == null) {
                    missing.add(prayer)
                } else {
                    map[prayer] = toZoned(at, zone)
                }
            }
            // SPEC: Umm al-Qura's own seasonal rule — during Ramadan the calendar puts isha
            // 120 minutes after maghrib instead of 90. The month comes from the Umm al-Qura
            // Hijri calendar itself, not from an estimate. Only the Umm al-Qura method.
            if (params().method == com.batoulapps.adhan.CalculationMethod.UMM_AL_QURA &&
                isRamadan(date)
            ) {
                val maghrib = map[Prayer.MAGHRIB]
                if (maghrib != null) map[Prayer.ISHA] = maghrib.plusMinutes(120)
            }
            // The user's manual ± minutes are applied after calculation, so the
            // calculation settings and the correction stay independent.
            for (prayer in Prayer.all) {
                val offset = Prefs.minuteOffset(prayer)
                val base = map[prayer] ?: continue
                if (offset != 0) map[prayer] = base.plusMinutes(offset.toLong())
            }
            return DayTimes(date, map, missing)
        }
    }

    /** Month 9 of the Umm al-Qura Hijri calendar. */
    fun isRamadan(date: LocalDate): Boolean = try {
        HijrahDate.from(date).get(java.time.temporal.ChronoField.MONTH_OF_YEAR) == 9
    } catch (e: RuntimeException) {
        false
    }

    private fun toZoned(date: Date, zone: ZoneId): ZonedDateTime =
        Instant.ofEpochMilli(date.time).atZone(zone)

    fun day(date: LocalDate): DayTimes {
        ensureMemorySignature()
        synchronized(memory) {
            memory[date]?.let { return it }
        }
        val computed = compute(date, Prefs.zone())
        synchronized(memory) {
            if (memory.size > 400) memory.clear()
            memory[date] = computed
        }
        return computed
    }

    fun today(now: ZonedDateTime = ZonedDateTime.now(Prefs.zone())): DayTimes = day(now.toLocalDate())

    fun next(now: ZonedDateTime = ZonedDateTime.now(Prefs.zone())): NextInfo {
        val today = day(now.toLocalDate())
        val tomorrow = day(now.toLocalDate().plusDays(1))

        for (prayer in Prayer.five) {
            val at = today.atOrNull(prayer) ?: continue
            if (at.isAfter(now)) {
                val previousPrayer = Prayer.five.lastOrNull {
                    val t = today.atOrNull(it) ?: return@lastOrNull false
                    t.isBefore(at) && !t.isAfter(now)
                }
                val previousAt = if (previousPrayer != null) {
                    today.at(previousPrayer)
                } else {
                    day(now.toLocalDate().minusDays(1)).at(Prayer.ISHA)
                }
                return NextInfo(
                    prayer = prayer,
                    at = at,
                    previous = previousPrayer ?: Prayer.ISHA,
                    previousAt = previousAt
                )
            }
        }
        // After Isha: the next prayer is tomorrow's Fajr.
        return NextInfo(
            prayer = Prayer.FAJR,
            at = tomorrow.at(Prayer.FAJR),
            previous = Prayer.ISHA,
            previousAt = today.at(Prayer.ISHA)
        )
    }

    /** The prayer whose time window we are currently in, or null before today's Fajr. */
    fun current(now: ZonedDateTime = ZonedDateTime.now(Prefs.zone())): Prayer? {
        val today = day(now.toLocalDate())
        return Prayer.five.lastOrNull { !today.at(it).isAfter(now) }
    }

    // ---------------------------------------------------------------- year cache

    private fun cacheKey(year: Int): String = CACHE_PREFIX + year + "_" + Prefs.calculationSignature().hashCode()

    /** A full Gregorian year of times, computed once and then read from the device. */
    fun year(context: Context, year: Int): List<DayTimes> {
        Prefs.init(context)
        val key = cacheKey(year)
        val stored = Prefs.cache().getString(key, null)
        if (stored != null) {
            val parsed = parseYear(stored)
            if (parsed != null) return parsed
        }
        val zone = Prefs.zone()
        val dates = ArrayList<LocalDate>(366)
        var date = LocalDate.of(year, 1, 1)
        while (date.year == year) {
            dates.add(date)
            date = date.plusDays(1)
        }
        val days = computeMany(dates, zone)
        Prefs.cache().edit().putString(key, serializeYear(days)).apply()
        return days
    }

    private fun serializeYear(days: List<DayTimes>): String {
        val sb = StringBuilder(days.size * 60)
        for (d in days) {
            sb.append(d.date.toEpochDay())
            for (p in Prayer.all) sb.append('|').append(d.at(p).toEpochSecond())
            sb.append('\n')
        }
        return sb.toString()
    }

    private fun parseYear(raw: String): List<DayTimes>? {
        return try {
            val zone = Prefs.zone()
            val out = ArrayList<DayTimes>(380)
            for (line in raw.lineSequence()) {
                if (line.isBlank()) continue
                val parts = line.split('|')
                if (parts.size != 7) continue
                val date = LocalDate.ofEpochDay(parts[0].toLong())
                val map = HashMap<Prayer, ZonedDateTime>(6)
                Prayer.all.forEachIndexed { index, prayer ->
                    map[prayer] = Instant.ofEpochSecond(parts[index + 1].toLong()).atZone(zone)
                }
                out.add(DayTimes(date, map))
            }
            if (out.isEmpty()) null else out
        } catch (e: Exception) {
            null
        }
    }
}
