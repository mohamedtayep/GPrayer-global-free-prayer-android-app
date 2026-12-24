package com.gprayer.app.widget

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.os.Build
import android.os.Bundle
import android.os.SystemClock
import android.util.TypedValue
import android.view.Gravity
import android.view.View
import android.widget.RemoteViews
import com.gprayer.app.R
import com.gprayer.app.core.Prefs
import com.gprayer.app.core.TimesRepository
import com.gprayer.app.ui.MainActivity
import java.time.ZonedDateTime

/**
 * Four widget designs share one renderer. Each provider carries its own style
 * and its own default size, so the launcher shows four different widgets in the
 * picker instead of one widget stretched to fit.
 */
object Widgets {

    /** Two designs only: the geometric one and the small one. */
    val providers: List<Class<out BaseWidget>> = listOf(
        GeometricWidgetProvider::class.java,
        MinimalWidgetProvider::class.java,
        PrayerWidgetProvider::class.java,
        BarWidgetProvider::class.java,
        TallWidgetProvider::class.java,
        WideWidgetProvider::class.java
    )

    fun render(context: Context, manager: AppWidgetManager, widgetId: Int, style: String) {
        val options: Bundle = manager.getAppWidgetOptions(widgetId)
        var widthDp = options.getInt(AppWidgetManager.OPTION_APPWIDGET_MIN_WIDTH, 110)
        var heightDp = options.getInt(AppWidgetManager.OPTION_APPWIDGET_MIN_HEIGHT, 110)
        // «Tap to open this app so your widget can refresh» = رسالة المشغّل نفسه، ومعناها إن
        // مفيش RemoteViews اتسلّمت أبدًا: أي استثناء في الرسم كان بيمنع الويدجت من الظهور.
        // دلوقتي كل محاولة محاطة، وفيه بديل مضمون لو الرسم فشل، فالمشغّل مايشوفش فراغ.
        // مكانش اتظبط بعد: مفيش أرقام. القيم الافتراضية كانت بتعرض القاهرة بساعة الجهاز
        // «وقت صلاة غلط قبل أول فتح أسوأ من إنه يبان فاضي»: مفيش رسم غير لما المكان
        // والمنطقة يبقوا محفوظين ومتطابقين، والوقت الجاي يبقى معقول
        if (!canRenderTimes(context)) {
            pushFallback(context, manager, widgetId)
            return
        }
        var attempt = 0
        while (attempt < 2) {
            try {
                val rendered = WidgetRenderer.renderWithAnchor(
                    context,
                    widthDp.coerceIn(60, 420),
                    heightDp.coerceIn(40, 420),
                    forceStyle = style
                )
                val views = RemoteViews(context.packageName, R.layout.widget_prayer)
                views.setImageViewBitmap(R.id.widget_image, rendered.bitmap)
                placeCountdown(context, views, rendered.countdown, widthDp, heightDp)
                views.setOnClickPendingIntent(R.id.widget_image, openApp(context))
                manager.updateAppWidget(widgetId, views)
                return
            } catch (t: Throwable) {
                // صورة كبيرة اترفضت من المشغّل: نجرب أصغر مرة واحدة قبل البديل النصي.
                attempt++
                widthDp = (widthDp * 2 / 3).coerceAtLeast(60)
                heightDp = (heightDp * 2 / 3).coerceAtLeast(40)
            }
        }
        pushFallback(context, manager, widgetId)
    }

    /**
     * بوابة الودجت: مكان متحدد + منطقة محفوظة مطابقة + وقت جاي معقول.
     * أي شرط يسقط → البديل «افتح التطبيق»، مش رقم محسوب بمنطقة غلط.
     */
    /** المكان اتغير: نثبّت المنطقة ونبعت تحديث فوري لكل نسخ الودجت. */
    fun placeChanged(context: Context) {
        Prefs.init(context)
        Prefs.rememberPlaceZone()
        refreshAll(context)
    }

    internal fun canRenderTimes(context: Context): Boolean {
        Prefs.init(context)
        if (!Prefs.widgetPlaceReady()) return false
        val zone = runCatching { Prefs.zone() }.getOrNull() ?: return false
        val next = runCatching { TimesRepository.next(ZonedDateTime.now(zone)) }.getOrNull() ?: return false
        val now = ZonedDateTime.now(zone)
        // وقت فات أكتر من ساعتين = حساب بمنطقة غلط
        return next.at.plusHours(2).isAfter(now)
    }

    /** بديل بسيط ونص بلغة التطبيق: الويدجت يفضل موجود بدل رسالة المشغّل الإنجليزية. */
    private fun pushFallback(context: Context, manager: AppWidgetManager, widgetId: Int) {
        try {
            val localized = com.gprayer.app.core.LocaleHelper.localized(context)
            val views = RemoteViews(context.packageName, R.layout.widget_fallback)
            views.setTextViewText(R.id.widget_fallback_text, localized.getString(R.string.widget_need_open))
            views.setOnClickPendingIntent(R.id.widget_fallback_root, openApp(context))
            manager.updateAppWidget(widgetId, views)
        } catch (t: Throwable) {
            // لا شيء آخر ممكن نعمله؛ المحاولة القادمة (كل صلاة) هتعيد الرسم.
        }
    }

    /**
     * SPEC: day 1 — the countdown is a Chronometer, ticked by the launcher itself.
     * It is positioned exactly where the bitmap used to paint the text, so the design
     * is unchanged while the app stops waking up every minute.
     */
    private fun placeCountdown(
        context: Context,
        views: RemoteViews,
        anchor: WidgetRenderer.Countdown?,
        widthDp: Int,
        heightDp: Int
    ) {
        val remaining = try {
            val now = ZonedDateTime.now(Prefs.zone())
            TimesRepository.next(now).at.toInstant().toEpochMilli() - System.currentTimeMillis()
        } catch (e: Exception) {
            -1L
        }
        if (anchor == null || remaining <= 0) {
            views.setViewVisibility(R.id.widget_countdown, View.GONE)
            return
        }
        views.setViewVisibility(R.id.widget_countdown, View.VISIBLE)
        views.setTextViewTextSize(R.id.widget_countdown, TypedValue.COMPLEX_UNIT_PX, anchor.textSizePx)
        views.setTextColor(R.id.widget_countdown, anchor.color)
        val gravity = when (anchor.align) {
            android.graphics.Paint.Align.CENTER -> Gravity.CENTER_HORIZONTAL
            android.graphics.Paint.Align.LEFT -> if (anchor.rtl) Gravity.END else Gravity.START
            else -> if (anchor.rtl) Gravity.START else Gravity.END
        }
        views.setInt(R.id.widget_countdown, "setGravity", gravity or Gravity.TOP)
        val density = context.resources.displayMetrics.density
        val widthPx = (widthDp * density).toInt()
        val topPx = (anchor.baseline - anchor.textSizePx).toInt().coerceAtLeast(0)
        val leftPx = if (anchor.align == android.graphics.Paint.Align.CENTER) 0
            else if (gravity == Gravity.START) anchor.x.toInt()
            else (widthPx - anchor.x).toInt()
        val rightPx = if (anchor.align == android.graphics.Paint.Align.CENTER) 0
            else if (gravity == Gravity.START) (widthPx - anchor.x).toInt().coerceAtLeast(0)
            else anchor.x.toInt()
        views.setViewPadding(R.id.widget_countdown, leftPx, topPx, rightPx, 0)
        views.setChronometerCountDown(R.id.widget_countdown, true)
        views.setChronometer(R.id.widget_countdown, SystemClock.elapsedRealtime() + remaining, null, true)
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
        WideWidgetProvider::class.java -> "geometric"
        MinimalWidgetProvider::class.java -> "minimal"
        TallWidgetProvider::class.java -> "minimal"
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
