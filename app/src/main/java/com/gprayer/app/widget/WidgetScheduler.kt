package com.gprayer.app.widget

import android.app.AlarmManager
import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.os.Build
import com.gprayer.app.core.Prefs
import com.gprayer.app.core.TimesRepository
import java.time.ZonedDateTime

/**
 * SPEC: day 1 — the countdown is a Chronometer in the RemoteViews, so the app no
 * longer wakes every minute. One alarm is set at the next prayer boundary: that is
 * the only moment the drawn card (times, ring, "next prayer") actually changes.
 */
object WidgetScheduler {

    private const val REQUEST_CODE = 9001

    private fun pendingIntent(context: Context): PendingIntent {
        val intent = Intent(context, PrayerWidgetProvider::class.java).apply {
            action = PrayerWidgetProvider.ACTION_TICK
        }
        var flags = PendingIntent.FLAG_UPDATE_CURRENT
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) flags = flags or PendingIntent.FLAG_IMMUTABLE
        return PendingIntent.getBroadcast(context, REQUEST_CODE, intent, flags)
    }

    fun hasWidgets(context: Context): Boolean = Widgets.hasAny(context)

    /**
     * SPEC: a launch only re-arms the widget tick when the widget set or the place changed;
     * an unchanged launch must not touch AlarmManager at all.
     */
    fun isUpToDate(context: Context): Boolean {
        Prefs.init(context)
        val stored = context.getSharedPreferences("widget_tick", android.content.Context.MODE_PRIVATE)
            .getString("signature", "").orEmpty()
        return stored == signature(context)
    }

    /**
     * What the drawn card depends on. The language, the design and the Hijri offset change the
     * picture just as the place does, so a phone that only switched language has to re-arm.
     */
    private fun signature(context: Context): String {
        Prefs.init(context)
        return listOf(
            hasWidgets(context), Prefs.lat, Prefs.lon, Prefs.method.key,
            Prefs.language, Prefs.widgetStyle, Prefs.hijriOffset, Prefs.theme.name
        ).joinToString("|")
    }

    private fun storeSignature(context: Context) {
        context.getSharedPreferences("widget_tick", android.content.Context.MODE_PRIVATE)
            .edit().putString("signature", signature(context)).apply()
    }

    fun ensureTick(context: Context) {
        if (hasWidgets(context)) scheduleNextTick(context) else cancelTick(context)
        storeSignature(context)
    }

    fun scheduleNextTick(context: Context) {
        val manager = context.getSystemService(Context.ALARM_SERVICE) as? AlarmManager ?: return
        Prefs.init(context)
        val next = try {
            TimesRepository.next(ZonedDateTime.now(Prefs.zone())).at.toInstant().toEpochMilli() + 2_000L
        } catch (e: Exception) {
            System.currentTimeMillis() + 60 * 60 * 1000L
        }
        val pi = pendingIntent(context)
        // Android 12 can withhold exact alarms. Asking first keeps the card on a batched alarm
        // instead of throwing at every prayer boundary; the launcher's own 30-minute update is
        // the backstop when the system delays it.
        val exact = Build.VERSION.SDK_INT < Build.VERSION_CODES.S || manager.canScheduleExactAlarms()
        try {
            when {
                Build.VERSION.SDK_INT >= Build.VERSION_CODES.M && exact ->
                    manager.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, next, pi)
                Build.VERSION.SDK_INT >= Build.VERSION_CODES.M ->
                    manager.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, next, pi)
                else ->
                    manager.setExact(AlarmManager.RTC_WAKEUP, next, pi)
            }
        } catch (e: SecurityException) {
            manager.set(AlarmManager.RTC_WAKEUP, next, pi)
        }
    }

    fun cancelTick(context: Context) {
        val manager = context.getSystemService(Context.ALARM_SERVICE) as? AlarmManager ?: return
        val intent = Intent(context, PrayerWidgetProvider::class.java).apply {
            action = PrayerWidgetProvider.ACTION_TICK
        }
        val flags = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M)
            PendingIntent.FLAG_NO_CREATE or PendingIntent.FLAG_IMMUTABLE
        else PendingIntent.FLAG_NO_CREATE
        val pi = PendingIntent.getBroadcast(context, REQUEST_CODE, intent, flags)
        if (pi != null) {
            manager.cancel(pi)
            pi.cancel()
        }
    }
}
