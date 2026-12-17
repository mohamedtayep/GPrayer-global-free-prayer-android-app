package com.gprayer.app.widget

import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.Context
import android.os.Bundle
import com.gprayer.app.core.Prefs

/** Shared lifecycle for the four widget designs. */
abstract class BaseWidget : AppWidgetProvider() {

    abstract val style: String

    override fun onUpdate(context: Context, appWidgetManager: AppWidgetManager, appWidgetIds: IntArray) {
        Prefs.init(context)
        for (id in appWidgetIds) Widgets.render(context, appWidgetManager, id, style)
        WidgetScheduler.ensureTick(context)
    }

    override fun onAppWidgetOptionsChanged(
        context: Context,
        appWidgetManager: AppWidgetManager,
        appWidgetId: Int,
        newOptions: Bundle
    ) {
        Widgets.render(context, appWidgetManager, appWidgetId, style)
        WidgetScheduler.ensureTick(context)
    }

    override fun onEnabled(context: Context) {
        Prefs.init(context)
        WidgetScheduler.ensureTick(context)
        Widgets.refreshAll(context)
    }

    override fun onDisabled(context: Context) {
        if (!Widgets.hasAny(context)) WidgetScheduler.cancelTick(context)
    }
}
