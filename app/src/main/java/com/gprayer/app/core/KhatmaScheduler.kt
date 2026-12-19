package com.gprayer.app.core

import android.app.AlarmManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.os.Build
import com.gprayer.app.notify.KhatmaReceiver
import java.time.LocalDate
import java.time.ZonedDateTime
import kotlin.math.ceil

/**
 * The khatma as a system rather than a counter.
 *
 * The plan is either a duration or an end date. The daily portion is never stored as a
 * fixed number: it is worked out from what is left and how many days are left, so a day
 * that is missed is spread over the days remaining without anyone pressing anything. The
 * explicit "spread it again" button does the same sum and tells the reader the new portion.
 *
 * Ayahs, not pages: the reading position and the memorisation plan both count ayahs, and
 * the mushaf page is a way of drawing them, not a unit of reading.
 *
 * SPEC: day 3 - duration or end date, portion from what is left, automatic redistribution.
 */
object KhatmaScheduler {

    private const val REQUEST = 8100

    /** Every ayah in the mushaf. */
    const val TOTAL = 6236

    private const val K_MODE = "khatma_mode"
    private const val K_START = "khatma_plan_start"
    private const val K_DAYS = "khatma_plan_days"
    private const val K_END = "khatma_plan_end"
    private const val K_DONE = "khatma_done_ayahs"
    private const val K_TODAY_DAY = "khatma_today_day"
    private const val K_TODAY = "khatma_today_ayahs"
    private const val K_MIGRATED = "khatma_migrated_to_ayahs"

    enum class Mode { DAYS, DATE }

    data class Plan(
        val mode: Mode,
        val start: Long,
        val end: Long,
        val days: Int,
        val done: Int,
        val doneToday: Int,
        val todayDay: Long
    )

    // ---- the plan ---------------------------------------------------------

    fun plan(context: Context, today: Long = LocalDate.now(com.gprayer.app.core.Prefs.zone()).toEpochDay()): Plan {
        Prefs.init(context)
        migrate(context)
        val p = Prefs.cache()
        val mode = if (p.getString(K_MODE, "days") == "date") Mode.DATE else Mode.DAYS
        val start = p.getLong(K_START, 0L).let { if (it > 0L) it else today }
        val days = p.getInt(K_DAYS, 30).coerceIn(1, 3650)
        val storedEnd = p.getLong(K_END, 0L)
        val end = when {
            mode == Mode.DATE && storedEnd >= start -> storedEnd
            else -> start + days - 1
        }
        val done = p.getInt(K_DONE, 0).coerceIn(0, TOTAL)
        return Plan(
            mode = mode,
            start = start,
            end = end,
            days = (end - start + 1).toInt().coerceAtLeast(1),
            done = done,
            doneToday = p.getInt(K_TODAY, 0),
            todayDay = p.getLong(K_TODAY_DAY, 0L)
        )
    }

    fun setDuration(context: Context, days: Int, today: Long = LocalDate.now(com.gprayer.app.core.Prefs.zone()).toEpochDay()) {
        Prefs.init(context)
        val safe = days.coerceIn(1, 3650)
        Prefs.cache().edit()
            .putString(K_MODE, "days")
            .putInt(K_DAYS, safe)
            .putLong(K_START, today)
            .putLong(K_END, today + safe - 1)
            .apply()
    }

    fun setEndDate(context: Context, end: LocalDate, today: Long = LocalDate.now(com.gprayer.app.core.Prefs.zone()).toEpochDay()) {
        Prefs.init(context)
        val endDay = end.toEpochDay().coerceAtLeast(today)
        Prefs.cache().edit()
            .putString(K_MODE, "date")
            .putLong(K_START, today)
            .putLong(K_END, endDay)
            .putInt(K_DAYS, (endDay - today + 1).toInt().coerceAtLeast(1))
            .apply()
    }

    fun restart(context: Context, today: Long = LocalDate.now(com.gprayer.app.core.Prefs.zone()).toEpochDay()) {
        Prefs.init(context)
        Prefs.cache().edit()
            .putInt(K_DONE, 0)
            .putInt(K_TODAY, 0)
            .putLong(K_TODAY_DAY, 0L)
            .putLong(K_START, today)
            .apply()
    }

    fun remaining(context: Context): Int = (TOTAL - plan(context).done).coerceAtLeast(0)

    /**
     * True once a khatma plan was actually started or read from. A plan object always exists
     * (it defaults to thirty days from today), so this is what tells a card whether the reader
     * has ever used the khatma — without it a fresh install would show «٠٪ من الختمة».
     */
    fun started(context: Context): Boolean {
        Prefs.init(context)
        val p = Prefs.cache()
        return p.getLong(K_START, 0L) > 0L || p.getInt(K_DONE, 0) > 0 || Prefs.khatmaPagesDone > 0
    }

    /** Days still available, counting today. Never below one, so the sum always divides. */
    fun daysLeft(context: Context, today: Long = LocalDate.now(com.gprayer.app.core.Prefs.zone()).toEpochDay()): Int {
        val plan = plan(context, today)
        return (plan.end - today + 1).toInt().coerceAtLeast(1)
    }

    /**
     * Today's portion: what is left, over the days that are left. A missed day needs no
     * special case - the next morning this number is simply bigger.
     */
    fun dailyAyahs(context: Context, today: Long = LocalDate.now(com.gprayer.app.core.Prefs.zone()).toEpochDay()): Int {
        val left = remaining(context)
        if (left <= 0) return 0
        val days = daysLeft(context, today)
        return ceil(left.toDouble() / days).toInt().coerceIn(1, left)
    }

    /** Records that today's portion was read. Returns how many ayahs are done in total. */
    fun markRead(context: Context, today: Long = LocalDate.now(com.gprayer.app.core.Prefs.zone()).toEpochDay()): Int {
        Prefs.init(context)
        val plan = plan(context, today)
        val portion = dailyAyahs(context, today)
        val done = (plan.done + portion).coerceAtMost(TOTAL)
        val todayDone = if (plan.todayDay == today) plan.doneToday + portion else portion
        Prefs.cache().edit()
            .putInt(K_DONE, done)
            .putInt(K_TODAY, todayDone)
            .putLong(K_TODAY_DAY, today)
            .apply()
        return done
    }

    /**
     * Spreads what is left over the days that are left and returns the new daily portion.
     * The plan's end date does not move: the reading bends, the deadline does not.
     */
    fun redistribute(context: Context, today: Long = LocalDate.now(com.gprayer.app.core.Prefs.zone()).toEpochDay()): Int =
        dailyAyahs(context, today)

    /** How the reader is doing against the straight line from start to end. */
    fun status(context: Context, today: Long = LocalDate.now(com.gprayer.app.core.Prefs.zone()).toEpochDay()): Pair<Status, Int> {
        val plan = plan(context, today)
        val elapsed = (today - plan.start + 1).toInt().coerceIn(1, plan.days)
        val expected = (TOTAL.toLong() * elapsed / plan.days).toInt().coerceIn(0, TOTAL)
        val diff = expected - plan.done
        return when {
            diff > 0 -> Status.BEHIND to diff
            diff < 0 -> Status.AHEAD to -diff
            else -> Status.ON_TRACK to 0
        }
    }

    enum class Status { BEHIND, AHEAD, ON_TRACK }

    fun progressPercent(context: Context): Int {
        val done = plan(context).done
        return (done * 100.0 / TOTAL).toInt().coerceIn(0, 100)
    }

    /**
     * Older builds counted mushaf pages. The page count is turned into an ayah count once,
     * so a plan that was already running keeps its place instead of starting from zero.
     */
    private fun migrate(context: Context) {
        val p = Prefs.cache()
        if (p.getBoolean(K_MIGRATED, false)) return
        val pages = Prefs.khatmaPagesDone
        val editor = p.edit().putBoolean(K_MIGRATED, true)
        if (pages > 0 && p.getInt(K_DONE, 0) == 0) {
            editor.putInt(K_DONE, (pages.toLong() * TOTAL / 604).toInt())
        }
        val legacyStart = Prefs.khatmaStart
        if (legacyStart > 0L && p.getLong(K_START, 0L) == 0L) {
            editor.putLong(K_START, legacyStart)
            editor.putInt(K_DAYS, Prefs.khatmaDays.coerceIn(1, 3650))
        }
        editor.apply()
    }

    // ---- the daily reminder (unchanged behaviour) -------------------------


    /**
     * Where today's portion starts and ends, in ayahs. The portion is a run of the mushaf
     * from what has been read, so the notification can name it instead of only counting it.
     */
    fun portionStart(context: Context, today: Long = LocalDate.now(com.gprayer.app.core.Prefs.zone()).toEpochDay()): Pair<Int, Int> =
        ReadingPosition.at(plan(context, today).done + 1)

    fun portionEnd(context: Context, today: Long = LocalDate.now(com.gprayer.app.core.Prefs.zone()).toEpochDay()): Pair<Int, Int> {
        val plan = plan(context, today)
        val portion = dailyAyahs(context, today)
        if (portion <= 0) return ReadingPosition.at(TOTAL)
        return ReadingPosition.at((plan.done + portion).coerceAtMost(TOTAL))
    }

    /** "البقرة ٢٥–٢٩", the way the portion reads on the notification and on the screen. */
    fun portionLabel(context: Context, today: Long = LocalDate.now(com.gprayer.app.core.Prefs.zone()).toEpochDay()): String {
        val start = portionStart(context, today)
        val end = portionEnd(context, today)
        val name = QuranMeta.name(start.first)
        val from = HifzDigits.of(start.second)
        if (start.first == end.first) {
            return name + " " + from + "\u2013" + HifzDigits.of(end.second)
        }
        return name + " " + from + " \u2190 " + QuranMeta.name(end.first) + " " + HifzDigits.of(end.second)
    }

    /** Puts the reminder back on the calendar after a day was read or skipped. */
    fun afterPortionRead(context: Context, today: Long = LocalDate.now(com.gprayer.app.core.Prefs.zone()).toEpochDay()) {
        reschedule(context)
    }

    fun reschedule(context: Context) {
        Prefs.init(context)
        val manager = context.getSystemService(Context.ALARM_SERVICE) as? AlarmManager ?: return
        val intent = Intent(context, KhatmaReceiver::class.java)
        var flags = PendingIntent.FLAG_UPDATE_CURRENT
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) flags = flags or PendingIntent.FLAG_IMMUTABLE
        val pi = PendingIntent.getBroadcast(context, REQUEST, intent, flags)

        val hour = Prefs.khatmaReminderHour
        if (hour < 0) {
            manager.cancel(pi)
            return
        }
        val zone = Prefs.zone()
        var next = ZonedDateTime.now(zone).withHour(hour).withMinute(0).withSecond(0).withNano(0)
        if (!next.isAfter(ZonedDateTime.now(zone))) next = next.plusDays(1)
        val millis = next.toInstant().toEpochMilli()
        try {
            when {
                Build.VERSION.SDK_INT >= Build.VERSION_CODES.S && !manager.canScheduleExactAlarms() ->
                    manager.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, millis, pi)
                Build.VERSION.SDK_INT >= Build.VERSION_CODES.M ->
                    manager.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, millis, pi)
                else -> manager.set(AlarmManager.RTC_WAKEUP, millis, pi)
            }
        } catch (e: SecurityException) {
            manager.set(AlarmManager.RTC_WAKEUP, millis, pi)
        }
    }

    /** The old page-based portion, kept for the reminder that still speaks in pages. */
    fun dailyPages(): Int = maxOf(1, (604 + Prefs.khatmaDays - 1) / Prefs.khatmaDays)

    fun expectedByToday(): Int {
        val start = Prefs.khatmaStart
        if (start <= 0L) return 0
        val elapsed = (LocalDate.now(com.gprayer.app.core.Prefs.zone()).toEpochDay() - start + 1).coerceAtLeast(0)
        return (elapsed * dailyPages()).coerceAtMost(604).toInt()
    }
}
