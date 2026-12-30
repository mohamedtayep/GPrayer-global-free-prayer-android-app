package com.gprayer.app.widget

import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.Context
import android.content.Intent
import android.os.Bundle
import com.gprayer.app.core.Prefs

/**
 * الودجت الوحيد. مفيش «أنماط» ولا providers تانية: التصميم واحد والمقاس بيتوسّع.
 *
 * قرار محمد (٣٠ ديسمبر): الودجت القديم كله اتشال، وده بديله — بيتحدّث مع كل صلاة،
 * وبعد تغيير الوقت/المنطقة/التاريخ، وبعد تحديث الباكدج، وبنبضة من WidgetScheduler.
 */
class PrayerWidgetProvider : AppWidgetProvider() {

    override fun onUpdate(context: Context, manager: AppWidgetManager, ids: IntArray) {
        Prefs.init(context)
        for (id in ids) Widgets.render(context, manager, id)
        WidgetScheduler.ensureTick(context)
    }

    override fun onAppWidgetOptionsChanged(
        context: Context,
        manager: AppWidgetManager,
        widgetId: Int,
        newOptions: Bundle
    ) {
        Prefs.init(context)
        Widgets.render(context, manager, widgetId)
        WidgetScheduler.ensureTick(context)
    }

    override fun onReceive(context: Context, intent: Intent) {
        super.onReceive(context, intent)
        when (intent.action) {
            ACTION_TICK,
            Intent.ACTION_MY_PACKAGE_REPLACED,
            Intent.ACTION_TIME_CHANGED,
            Intent.ACTION_TIMEZONE_CHANGED,
            Intent.ACTION_DATE_CHANGED -> {
                Prefs.init(context)
                Widgets.refreshAll(context)
                WidgetScheduler.ensureTick(context)
            }
        }
    }

    override fun onEnabled(context: Context) {
        Prefs.init(context)
        WidgetScheduler.ensureTick(context)
        Widgets.refreshAll(context)
    }

    override fun onDisabled(context: Context) {
        if (!Widgets.hasAny(context)) WidgetScheduler.cancelTick(context)
    }

    companion object {
        const val ACTION_TICK = "com.gprayer.app.action.WIDGET_TICK"

        fun refreshAll(context: Context) = Widgets.refreshAll(context)
    }
}
