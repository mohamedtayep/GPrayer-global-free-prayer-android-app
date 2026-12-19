package com.gprayer.app.core

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject
import java.time.LocalDate

/**
 * Everything the memorisation screens remember.
 *
 * It lives in the app's one preferences file on purpose: [Backup] already exports every
 * key it finds there, so memorisation progress rides along with the settings and comes
 * back on restore without a second backup format to keep in step.
 *
 * SPEC: day 3 - progress in the backup, offline only.
 */
object HifzPrefs {

    private const val K_ITEMS = "hifz_items"
    private const val K_SURAH = "hifz_plan_surah"
    private const val K_FROM = "hifz_plan_from"
    private const val K_TO = "hifz_plan_to"
    private const val K_DAILY = "hifz_daily_target"
    private const val K_LAST_DAY = "hifz_last_day"
    private const val K_STREAK = "hifz_streak"
    private const val K_REMINDER_HOUR = "hifz_reminder_hour"
    private const val K_DAYS = "hifz_plan_days"

    /** Every weekday set: the default plan runs daily. */
    private const val ALL_DAYS = 0x7F

    /** The plan: one surah at a time, a run of ayahs inside it. */
    data class Plan(val surah: Int, val from: Int, val to: Int) {
        val ayahCount: Int get() = (to - from + 1).coerceAtLeast(0)
    }

    fun plan(context: Context): Plan {
        Prefs.init(context)
        val surah = Prefs.cache().getInt(K_SURAH, 1).coerceIn(1, QuranMeta.SURAH_COUNT)
        val total = QuranMeta.ayahCounts[surah - 1]
        val from = Prefs.cache().getInt(K_FROM, 1).coerceIn(1, total)
        val to = Prefs.cache().getInt(K_TO, minOf(total, from + 4)).coerceIn(from, total)
        return Plan(surah, from, to)
    }

    fun setPlan(context: Context, surah: Int, from: Int, to: Int) {
        Prefs.init(context)
        val safeSurah = surah.coerceIn(1, QuranMeta.SURAH_COUNT)
        val total = QuranMeta.ayahCounts[safeSurah - 1]
        val safeFrom = from.coerceIn(1, total)
        val safeTo = to.coerceIn(safeFrom, total)
        Prefs.cache().edit()
            .putInt(K_SURAH, safeSurah)
            .putInt(K_FROM, safeFrom)
            .putInt(K_TO, safeTo)
            .apply()
        seed(context, Plan(safeSurah, safeFrom, safeTo))
    }

    /** Adds the plan's ayahs that have no record yet. Existing progress is never touched. */
    fun seed(context: Context, plan: Plan) {
        val existing = items(context).associateBy { it.key }.toMutableMap()
        val today = LocalDate.now(com.gprayer.app.core.Prefs.zone()).toEpochDay()
        var changed = false
        for (ayah in plan.from..plan.to) {
            val key = "${plan.surah}:$ayah"
            if (existing.containsKey(key)) continue
            existing[key] = HifzItem(surah = plan.surah, ayah = ayah, dueDay = today)
            changed = true
        }
        if (changed) saveAll(context, existing.values.toList())
    }

    fun items(context: Context): List<HifzItem> {
        Prefs.init(context)
        val raw = Prefs.cache().getString(K_ITEMS, null) ?: return emptyList()
        return try {
            val array = JSONArray(raw)
            (0 until array.length()).mapNotNull { index ->
                val o = array.optJSONObject(index) ?: return@mapNotNull null
                HifzItem(
                    surah = o.optInt("surah", 0),
                    ayah = o.optInt("ayah", 0),
                    strength = o.optInt("strength", 0),
                    dueDay = o.optLong("due", 0L),
                    lastSeen = o.optLong("seen", 0L),
                    reps = o.optInt("reps", 0),
                    lapses = o.optInt("lapses", 0),
                    hidePercent = o.optInt("hide", 40)
                )
            }.filter { it.surah in 1..QuranMeta.SURAH_COUNT && it.ayah > 0 }
        } catch (e: Exception) {
            emptyList()
        }
    }

    fun item(context: Context, surah: Int, ayah: Int): HifzItem? =
        items(context).firstOrNull { it.surah == surah && it.ayah == ayah }

    fun save(context: Context, item: HifzItem) {
        val all = items(context).toMutableList()
        val index = all.indexOfFirst { it.surah == item.surah && it.ayah == item.ayah }
        if (index >= 0) all[index] = item else all.add(item)
        saveAll(context, all)
    }

    fun saveAll(context: Context, items: List<HifzItem>) {
        Prefs.init(context)
        val array = JSONArray()
        for (item in items.sortedWith(compareBy({ it.surah }, { it.ayah }))) {
            array.put(JSONObject().apply {
                put("surah", item.surah)
                put("ayah", item.ayah)
                put("strength", item.strength)
                put("due", item.dueDay)
                put("seen", item.lastSeen)
                put("reps", item.reps)
                put("lapses", item.lapses)
                put("hide", item.hidePercent)
            })
        }
        Prefs.cache().edit().putString(K_ITEMS, array.toString()).apply()
    }

    /** The ayahs of the plan that are due today, in the order the scheduler wants them. */
    fun dueToday(context: Context, today: Long = LocalDate.now(com.gprayer.app.core.Prefs.zone()).toEpochDay()): List<HifzItem> {
        val plan = plan(context)
        val inPlan = items(context).filter { it.surah == plan.surah && it.ayah in plan.from..plan.to }
        return HifzScheduler.due(inPlan, today)
    }

    fun solidPercent(context: Context): Int {
        val plan = plan(context)
        return HifzScheduler.solidPercent(
            items(context).filter { it.surah == plan.surah && it.ayah in plan.from..plan.to }
        )
    }

    /** How many ayahs the memoriser means to do a day; 0 means "whatever is due". */
    fun dailyTarget(context: Context): Int {
        Prefs.init(context)
        return Prefs.cache().getInt(K_DAILY, 0)
    }

    fun setDailyTarget(context: Context, value: Int) {
        Prefs.init(context)
        Prefs.cache().edit().putInt(K_DAILY, value.coerceIn(0, 100)).apply()
    }

    /** Which hour the quiet daily memorisation reminder lands on; -1 means off. */
    fun reminderHour(context: Context): Int {
        Prefs.init(context)
        return Prefs.cache().getInt(K_REMINDER_HOUR, -1)
    }

    fun setReminderHour(context: Context, hour: Int) {
        Prefs.init(context)
        Prefs.cache().edit().putInt(K_REMINDER_HOUR, hour.coerceIn(-1, 23)).apply()
    }

    fun streak(context: Context): Int {
        Prefs.init(context)
        return Prefs.cache().getInt(K_STREAK, 0)
    }

    /**
     * Counts a day of practice. Two days in a row keeps the streak going, a gap starts it
     * again at one, and doing nothing twice in the same day changes nothing.
     */
    fun touchDay(context: Context, today: Long = LocalDate.now(com.gprayer.app.core.Prefs.zone()).toEpochDay()): Int {
        Prefs.init(context)
        val last = Prefs.cache().getLong(K_LAST_DAY, 0L)
        val streak = Prefs.cache().getInt(K_STREAK, 0)
        if (last == today) return streak
        val next = if (last == today - 1) streak + 1 else 1
        Prefs.cache().edit().putLong(K_LAST_DAY, today).putInt(K_STREAK, next).apply()
        return next
    }

    /**
     * The days of the week the plan runs on. Stored as a bit mask so it is one number in
     * the preferences file, and read back as real weekdays.
     */
    fun planDays(context: Context): Set<java.time.DayOfWeek> {
        Prefs.init(context)
        val mask = Prefs.cache().getInt(K_DAYS, ALL_DAYS)
        if (mask == 0) return java.time.DayOfWeek.values().toSet()
        return java.time.DayOfWeek.values().filter { mask and (1 shl (it.value - 1)) != 0 }.toSet()
    }

    fun setPlanDays(context: Context, days: Set<java.time.DayOfWeek>) {
        Prefs.init(context)
        if (days.isEmpty() || days.size == 7) {
            Prefs.cache().edit().putInt(K_DAYS, ALL_DAYS).apply()
            return
        }
        var mask = 0
        for (day in days) mask = mask or (1 shl (day.value - 1))
        Prefs.cache().edit().putInt(K_DAYS, mask).apply()
    }

    fun isPlanDay(context: Context, date: java.time.LocalDate = LocalDate.now(com.gprayer.app.core.Prefs.zone())): Boolean =
        planDays(context).contains(date.dayOfWeek)

    /**
     * What to sit down with today: the ayahs due, capped by the daily target when one is set.
     * The plan's days only decide whether there is a portion at all, not what is due.
     */
    fun todayQueue(context: Context, today: Long = LocalDate.now(com.gprayer.app.core.Prefs.zone()).toEpochDay()): List<HifzItem> {
        val due = dueToday(context, today)
        val target = dailyTarget(context)
        return if (target > 0) due.take(target) else due
    }
}
