package com.gprayer.app.widget

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.os.Build
import android.os.Bundle
import android.widget.RemoteViews
import com.gprayer.app.R
import com.gprayer.app.core.Prefs
import com.gprayer.app.ui.MainActivity

/**
 * Four widget designs share one renderer. Each provider carries its own style
 * and its own default size, so the launcher shows four different widgets in the
 * picker instead of one widget stretched to fit.
 */
object Widgets {

    /** Two designs only: the geometric one and the small one. */
    val providers: List<Class<out BaseWidget>> = listOf(
        GeometricWidgetProvider::class.java,
        MinimalWidgetProvider::class.java
    )

    fun render(context: Context, manager: AppWidgetManager, widgetId: Int, style: String) {
        val options: Bundle = manager.getAppWidgetOptions(widgetId)
        val widthDp = options.getInt(AppWidgetManager.OPTION_APPWIDGET_MIN_WIDTH, 110)
        val heightDp = options.getInt(AppWidgetManager.OPTION_APPWIDGET_MIN_HEIGHT, 110)
        val bitmap = WidgetRenderer.render(
            context,
            widthDp.coerceIn(60, 420),
            heightDp.coerceIn(40, 420),
            forceStyle = style
        )
        val views = RemoteViews(context.packageName, R.layout.widget_prayer)
        views.setImageViewBitmap(R.id.widget_image, bitmap)
        views.setOnClickPendingIntent(R.id.widget_image, openApp(context))
        try {
            manager.updateAppWidget(widgetId, views)
        } catch (e: Exception) {
            // Bitmap rejected by the launcher (too large): redraw smaller next tick.
        }
    }

    fun refreshAll(context: Context) {
        Prefs.init(context)
        val manager = AppWidgetManager.getInstance(context) ?: return
        for (provider in providers) {
            val style = styleOf(provider)
            val ids = manager.getAppWidgetIds(ComponentName(context, provider)) ?: continue
            for (id in ids) render(context, manager, id, style)
        }
    }

    fun styleOf(provider: Class<*>): String = when (provider) {
        GeometricWidgetProvider::class.java -> "geometric"
        MinimalWidgetProvider::class.java -> "minimal"
        BarWidgetProvider::class.java -> "bar"
        else -> "ornament"
    }

    fun hasAny(context: Context): Boolean {
        val manager = AppWidgetManager.getInstance(context) ?: return false
        for (provider in providers) {
            val ids = manager.getAppWidgetIds(ComponentName(context, provider))
            if (ids != null && ids.isNotEmpty()) return true
        }
        return false
    }

    fun openApp(context: Context): PendingIntent {
        val intent = Intent(context, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
        }
        val flags = PendingIntent.FLAG_UPDATE_CURRENT or
            (if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) PendingIntent.FLAG_IMMUTABLE else 0)
        return PendingIntent.getActivity(context, 10, intent, flags)
    }
}
