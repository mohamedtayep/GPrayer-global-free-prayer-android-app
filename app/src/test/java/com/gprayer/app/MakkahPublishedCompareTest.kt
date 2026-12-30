package com.gprayer.app

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.batoulapps.adhan.Coordinates
import com.batoulapps.adhan.Madhab
import com.batoulapps.adhan.PrayerTimes
import com.batoulapps.adhan.data.DateComponents
import com.gprayer.app.core.CountryMethods
import com.gprayer.app.core.TimesRepository
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale
import java.util.TimeZone
import kotlin.math.abs
import kotlin.math.roundToInt

/**
 * SPEC: the accuracy check against real published calendars. The app is computed for the exact
 * same days with the same method and zone as each published source, and every prayer is diffed
 * in minutes. A systematic deviation per prayer is reported as a constant, not as noise.
 *
 * Sources:
 *  - Makkah: King Fahd Complex, Umm al-Qura 1448 AH (355 days, 2026-06-16 .. 2027-06-05)
 *  - Cairo / Alexandria: Egyptian General Authority of Survey, 2027 (365 days)
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33], qualifiers = "ar-rEG-w411dp-h891dp-xxhdpi")
class MakkahPublishedCompareTest {

    private data class Source(
        val name: String,
        val file: String,
        val country: String,
        val lat: Double,
        val lon: Double,
        val zone: String,
        val expectedDays: Int,
        /** Cairo-style sheets carry a city/date/hijri header and ص/م markers. */
        val arabicSheet: Boolean
    )

    private val sources = listOf(
        // الملفات fixtures جوه الريبو (app/src/test/resources/published) — مش مجلد على
        // جهاز واحد. التست بيتخطّى برسالة واضحة لو الـfixture مش موجود.
        Source("makkah", "published/makkah-1448.csv", "SA", 21.42664, 39.82563, "Asia/Riyadh", 355, false),
        Source("riyadh", "published/riyadh-1448.csv", "SA", 24.68773, 46.72185, "Asia/Riyadh", 355, false),
        Source("cairo", "published/cairo-esa-2027.csv", "EG", 30.06263, 31.24967, "Africa/Cairo", 365, true),
        Source("alexandria", "published/alexandria-esa-2027.csv", "EG", 31.20176, 29.91582, "Africa/Cairo", 365, true)
    )

    private val prayers = listOf("fajr", "sunrise", "dhuhr", "asr", "maghrib", "isha")
    private val fmt = DateTimeFormatter.ofPattern("HH:mm")

    @Test
    fun everyPublishedCalendarAgainstTheApp() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val outDir = File("/tmp/published-compare").apply { mkdirs() }
        val allSummary = StringBuilder()
        val worst = sortedMapOf<String, Int>()
        for (source in sources) {
            val (text, perPrayerMax) = compare(context, source, outDir)
            allSummary.append(text).append('\n')
            for ((prayer, m) in perPrayerMax) {
                val key = "$prayer"
                if ((worst[key] ?: -1) < m) worst[key] = m
            }
        }
        allSummary.append("== overall (worst max deviation in any city) ==\n")
        for ((prayer, m) in worst) allSummary.append("$prayer max_abs=$m\n")
        File(outDir, "summary.txt").writeText(allSummary.toString())
        println(allSummary.toString())
    }

    private fun compare(context: Context, source: Source, outDir: File): Pair<String, Map<String, Int>> {
        val stream = javaClass.getResourceAsStream("/" + source.file)
        org.junit.Assume.assumeTrue(
            "${source.name}: الـfixture مش موجود (app/src/test/resources/${source.file}) — " +
                "حطّ ملف التقويم المنشور هناك وشغّل التست",
            stream != null
        )
        val lines = stream!!.bufferedReader().readLines().filter { it.isNotBlank() }
        val head = lines.first()
        val rows = lines.drop(1).map { it.split(",") }
        assertEquals("${source.name}: day count", source.expectedDays, rows.size)

        val params = CountryMethods.parameters(context, source.country)
        assertNotNull("${source.name}: no parameters for ${source.country}", params)
        val p = params!!
        p.madhab = Madhab.SHAFI
        val rule = p.highLatitudeRule.toString()

        val diffs = prayers.associateWith { mutableListOf<Int>() }.toMutableMap()
        val dhuhrSeconds = mutableListOf<Int>()
        val detail = StringBuilder("date,prayer,app,published,diff_minutes\n")
        val zone = ZoneId.of(source.zone)
        val old = TimeZone.getDefault()
        var firstDate = ""
        var lastDate = ""
        try {
            TimeZone.setDefault(TimeZone.getTimeZone(zone))
            val coordinates = Coordinates(source.lat, source.lon)
            for (row in rows) {
                val (date, publishedTimes) = if (source.arabicSheet) {
                    LocalDate.parse(row[1]) to row.subList(3, 9)
                } else {
                    LocalDate.parse(row[0]) to row.subList(1, 7)
                }
                if (firstDate.isEmpty()) firstDate = date.toString()
                lastDate = date.toString()
                val components = DateComponents(date.year, date.monthValue, date.dayOfMonth)
                val times = PrayerTimes(coordinates, components, p)
                var ishaOverride: java.util.Date? = null
                // SPEC: the app applies Umm al-Qura's Ramadan isha (maghrib + 120 min); the
                // comparison must apply the same rule or it would measure the rule as an error.
                if (source.country == "SA" && TimesRepository.isRamadan(date) &&
                    times.maghrib != null
                ) {
                    ishaOverride = java.util.Date(times.maghrib!!.time + 120 * 60_000L)
                }
                val app = mapOf(
                    "fajr" to times.fajr,
                    "sunrise" to times.sunrise,
                    "dhuhr" to times.dhuhr,
                    "asr" to times.asr,
                    "maghrib" to times.maghrib,
                    "isha" to (ishaOverride ?: times.isha)
                )
                for ((i, name) in prayers.withIndex()) {
                    val at = app[name]
                    val appText = at?.toInstant()?.atZone(zone)?.format(fmt) ?: "unavailable"
                    val pubText = publishedTimes[i].trim()
                    val d = if (at == null) null else minuteDiff(appText, pubText)
                    if (d != null) diffs[name]!!.add(d)
                    if (name == "dhuhr" && at != null) {
                        // Sub-minute view: is the +1 a rounding artefact or a real shift?
                        val appSec = at.time / 1000L
                        val pubSec = LocalTime24.parse(pubText).toLong()
                        val dayStart = at.toInstant().atZone(zone).toLocalDate()
                            .atStartOfDay(zone).toEpochSecond()
                        dhuhrSeconds.add((appSec - dayStart - pubSec).toInt())
                    }
                    detail.append("$date,$name,$appText,\"$pubText\",${d ?: ""}\n")
                }
            }
        } finally {
            TimeZone.setDefault(old)
        }
        File(outDir, "${source.name}-compare.csv").writeText(detail.toString())

        val out = StringBuilder()
        if (dhuhrSeconds.isNotEmpty()) {
            out.append("dhuhr_subminute: mean=${f2(dhuhrSeconds.average())}s min=${dhuhrSeconds.min()}s max=${dhuhrSeconds.max()}s\n")
        }
        val perPrayerMax = LinkedHashMap<String, Int>()
        out.append("== ${source.name} (${source.file.substringAfterLast('/')}) ==\n")
        out.append("days=${rows.size} ($firstDate .. $lastDate) method=${methodKey(source.country)} madhab=SHAFI zone=${source.zone}\n")
        out.append("coordinates=${source.lat},${source.lon} highLatitudeRule=$rule\n")
        out.append("prayer,max_abs,mean_abs,mean_signed,over2,under2,most_common_diffs\n")
        for (name in prayers) {
            val d = diffs[name]!!
            assertTrue("${source.name}/$name: no comparisons", d.isNotEmpty())
            val maxAbs = d.maxOf { abs(it) }
            perPrayerMax[name] = maxAbs
            val meanAbs = d.map { abs(it) }.average()
            val meanSigned = d.average()
            val over = d.count { it > 2 }
            val under = d.count { it < -2 }
            val distinct = d.groupingBy { it }.eachCount().entries
                .sortedByDescending { it.value }.take(5)
                .joinToString(" ") { "${it.key}:${it.value}" }
            out.append(
                "$name,$maxAbs,${f2(meanAbs)},${f2(meanSigned)},$over,$under,\"$distinct\"\n"
            )
        }
        return out.toString() to perPrayerMax
    }

    private fun methodKey(country: String) =
        when (country) { "SA" -> "UMM_AL_QURA"; "EG" -> "EGYPTIAN"; else -> "?" }

    private fun f2(v: Double) = String.format(Locale.ROOT, "%.2f", v)

    /** Minutes app − published. A 12h sheet without markers is disambiguated by the app time. */
    private fun minuteDiff(app: String, publishedRaw: String): Int {
        val a = LocalTime24.parse(app)
        val candidates = LocalTime24.candidates(publishedRaw)
        val best = candidates.minByOrNull { abs(it - a) } ?: return 0
        return ((a - best) / 60.0).roundToInt()
    }

    private object LocalTime24 {
        /** Accepts "HH:mm", "H:mm", and the Egyptian sheet's "5:18 ص" / "2:47 م". */
        fun parse(raw: String): Int {
            val s = raw.trim()
            val pm = s.contains('م')
            val am = s.contains('ص')
            val hm = s.replace("ص", "").replace("م", "").trim()
            val parts = hm.split(":")
            var h = parts[0].trim().toInt()
            val m = parts.getOrElse(1) { "0" }.trim().toInt()
            if (pm && h < 12) h += 12
            if (am && h == 12) h = 0
            return h * 3600 + m * 60
        }

        /** Both 12h readings of a sheet value that carries no ص/م marker. */
        fun candidates(raw: String): List<Int> {
            val s = raw.trim()
            val marked = s.contains('م') || s.contains('ص')
            if (marked) return listOf(parse(s))
            val parts = s.split(":")
            val h = parts[0].trim().toInt()
            val m = parts.getOrElse(1) { "0" }.trim().toInt()
            val base = (h % 12) * 3600 + m * 60
            return listOf(base, base + 12 * 3600)
        }
    }
}
