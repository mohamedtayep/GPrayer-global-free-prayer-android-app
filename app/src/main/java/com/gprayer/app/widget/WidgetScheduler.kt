package com.gprayer.app.widget

import android.app.AlarmManager
import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.os.Build

/**
 * The widget shows a live countdown, so it is redrawn once a minute while at
 * least one widget is on a home screen. The tick stops as soon as the last
 * widget is removed, so the app costs nothing when it is not in use.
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

    fun ensureTick(context: Context) {
        if (hasWidgets(context)) scheduleNextTick(context) else cancelTick(context)
    }

    fun scheduleNextTick(context: Context) {
        val manager = context.getSystemService(Context.ALARM_SERVICE) as? AlarmManager ?: return
        val now = System.currentTimeMillis()
        val next = now - now % 60_000L + 60_000L + 250L
        val pi = pendingIntent(context)
        try {
            when {
                Build.VERSION.SDK_INT >= Build.VERSION_CODES.S && !manager.canScheduleExactAlarms() ->
                    manager.setAndAllowWhileIdle(AlarmManager.RTC, next, pi)
                Build.VERSION.SDK_INT >= Build.VERSION_CODES.M ->
                    manager.setExactAndAllowWhileIdle(AlarmManager.RTC, next, pi)
                else ->
                    manager.setExact(AlarmManager.RTC, next, pi)
            }
        } catch (e: SecurityException) {
            manager.set(AlarmManager.RTC, next, pi)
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
