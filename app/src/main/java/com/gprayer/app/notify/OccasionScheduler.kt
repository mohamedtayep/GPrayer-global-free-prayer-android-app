package com.gprayer.app.notify

import android.app.AlarmManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.os.Build
import com.gprayer.app.core.HijriTable
import com.gprayer.app.core.Prefs
import java.time.LocalDate
import java.time.ZonedDateTime

/**
 * SPEC: the Islamic occasions are worked out on the phone from the Hijri table — no server, no
 * fixed Gregorian dates — and each one has its own switch.
 */
object OccasionScheduler {

    const val EXTRA_OCCASION = "occasion"

    const val RAMADAN = "ramadan"
    const val QADR = "qadr"
    const val EID_FITR = "eid_fitr"
    const val EID_ADHA = "eid_adha"
    const val ARAFAH = "arafah"
    const val ASHURA = "ashura"
    const val DHUL_HIJJAH = "dhul_hijjah"
    const val HIJRI_NEW_YEAR = "hijri_new_year"

    private const val REQUEST_BASE = 8600
    private const val HOUR = 20

    /** Every occasion the app can announce, in the order the settings screen lists them. */
    val ALL = listOf(RAMADAN, QADR, EID_FITR, EID_ADHA, ARAFAH, ASHURA, DHUL_HIJJAH, HIJRI_NEW_YEAR)

    /** (month, day) in the Hijri calendar, or null when the occasion has no single day. */
    fun dateOf(occasion: String): Pair<Int, Int>? = when (occasion) {
        RAMADAN -> 9 to 1
        QADR -> 9 to 27
        EID_FITR -> 10 to 1
        EID_ADHA -> 12 to 10
        ARAFAH -> 12 to 9
        ASHURA -> 1 to 10
        DHUL_HIJJAH -> 12 to 1
        HIJRI_NEW_YEAR -> 1 to 1
        else -> null
    }

    /** Is this occasion today, on the phone's own Hijri conversion? */
    fun isToday(occasion: String, today: LocalDate = LocalDate.now(Prefs.zone())): Boolean {
        val (month, day) = dateOf(occasion) ?: return false
        val (_, hijriMonth, hijriDay) = HijriTable.toHijri(today)
        return hijriMonth == month && hijriDay == day
    }

    private fun requestCode(occasion: String): Int = REQUEST_BASE + ALL.indexOf(occasion)

    private fun pendingIntent(context: Context, occasion: String): PendingIntent {
        val intent = Intent(context, OccasionReceiver::class.java).putExtra(EXTRA_OCCASION, occasion)
        var flags = PendingIntent.FLAG_UPDATE_CURRENT
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) flags = flags or PendingIntent.FLAG_IMMUTABLE
        return PendingIntent.getBroadcast(context, requestCode(occasion), intent, flags)
    }

    /** One alarm a day per enabled occasion; the receiver decides whether today is the day. */
    fun reschedule(context: Context) {
        Prefs.init(context)
        val manager = context.getSystemService(Context.ALARM_SERVICE) as? AlarmManager ?: return
        val master = Prefs.notificationsEnabled
        // بند ٢٠ (من المراجعة): التذكير كان بيتحسب بتوقيت الجهاز، والمستخدم اللي بيصلي
        // بمدينة تانية كان بياخده في ساعة غلط. التوقيت بقى توقيت المدينة المحفوظة زي باقي
        // التطبيق (Prefs.zone)، مش توقيت الهاتف.
        val now = ZonedDateTime.now(Prefs.zone())
        for (occasion in ALL) {
            val pending = pendingIntent(context, occasion)
            manager.cancel(pending)
            // المفتاح الرئيسي بيقفل كل حاجة (بند ٩).
            if (!master || !Prefs.occasionOn(occasion)) continue
            var next = now.withHour(HOUR).withMinute(0).withSecond(0).withNano(0)
            if (!next.isAfter(now)) next = next.plusDays(1)
            try {
                manager.setInexactRepeating(
                    AlarmManager.RTC_WAKEUP,
                    next.toInstant().toEpochMilli(),
                    AlarmManager.INTERVAL_DAY,
                    pending
                )
            } catch (e: Exception) {
                // A refused alarm leaves the switch on; the next launch arms it again.
            }
        }
    }
}
