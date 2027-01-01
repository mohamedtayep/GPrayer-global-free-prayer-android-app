package com.gprayer.app

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.gprayer.app.core.CalcMethod
import com.gprayer.app.core.Formats
import com.gprayer.app.core.Prayer
import com.gprayer.app.core.Prefs
import com.gprayer.app.core.TimesRepository
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.time.LocalDate

/**
 * جدول الشهر لازم يقول نفس أرقام شاشة المواقيت لنفس اليوم، والدقايق لازم تفضل ٠..٥٩.
 * (عيب ٣٠ ديسمبر في جولة QA: عمود العشاء كان بيقرأ ٦:٧٠ والصفوف كانت ثابتة طول الشهر.)
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33], qualifiers = "ar-rEG-w411dp-h891dp-xxhdpi")
class MonthTableMatchesTheDayTest {

    private fun prepare(): Context {
        val context = ApplicationProvider.getApplicationContext<Context>()
        Prefs.init(context)
        Prefs.city = "القاهرة"
        Prefs.cityManual = true
        Prefs.hasLocation = false
        Prefs.lat = 30.0444
        Prefs.lon = 31.2357
        Prefs.method = CalcMethod.EGYPTIAN
        Prefs.methodPickedByHand = true
        Prefs.language = "ar"
        return context
    }

    @Test
    fun everyDayOfTheTableMatchesTheTimesScreen() {
        val context = prepare()
        val year = 2026
        val table = TimesRepository.year(context, year).associateBy { it.date }
        assertTrue("الجدول فاضي", table.isNotEmpty())
        for (month in intArrayOf(1, 6, 12)) {
            for (day in 1..28) {
                val date = LocalDate.of(year, month, day)
                val row = table[date] ?: continue
                val single = TimesRepository.day(date)
                for (prayer in Prayer.five) {
                    val fromRow = row.at(prayer)
                    val fromDay = single.at(prayer)
                    assertEquals(
                        "$date $prayer: الجدول مش مطابق للشاشة",
                        fromDay.toInstant(), fromRow.toInstant()
                    )
                    val text = Formats.timeCompact(fromRow, context)
                    val minutes = text.substringAfter(':').filter { it.isDigit() }.toIntOrNull()
                    // أرقام عربية-هندية: بنقارن بالرقم اللي في النص بعد تحويله
                    val digits = text.map { c -> if (c in '٠'..'٩') ('0' + (c - '٠')) else c }.joinToString("")
                    val mins = digits.substringAfter(':').toIntOrNull()
                    assertTrue("$date $prayer: دقايق مستحيلة في '$text'", mins != null && mins in 0..59)
                }
            }
        }
    }

    /** المغرب بيتحرك خلال الشهر: صفوف الشهر مش ممكن تكون كلها نفس الرقم. */
    @Test
    fun theMonthIsNotOneRepeatedRow() {
        val context = prepare()
        val december = TimesRepository.year(context, 2026)
            .filter { it.date.monthValue == 12 }
            .map { Formats.timeCompact(it.at(Prayer.MAGHRIB), context) }
        assertTrue("الجدول كله نفس المغرب", december.distinct().size > 3)
    }
}
