package com.gprayer.app.widget

import android.content.Context
import android.content.Intent

/** The large ornate widget: today's times inside a quiet gold frame. */
class PrayerWidgetProvider : BaseWidget() {

    override val style: String = "ornament"

    companion object {
        const val ACTION_TICK = "com.gprayer.app.action.WIDGET_TICK"

        fun refreshAll(context: Context) = Widgets.refreshAll(context)
    }

    override fun onReceive(context: Context, intent: Intent) {
        super.onReceive(context, intent)
        if (intent.action == ACTION_TICK) {
            Widgets.refreshAll(context)
            if (WidgetScheduler.hasWidgets(context)) {
                WidgetScheduler.scheduleNextTick(context)
            } else {
                WidgetScheduler.cancelTick(context)
            }
        }
    }
}
