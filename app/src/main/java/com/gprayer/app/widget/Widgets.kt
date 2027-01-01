package com.gprayer.app.widget

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.res.Configuration
import android.os.Build
import android.os.SystemClock
import android.view.View
import android.widget.RemoteViews
import com.gprayer.app.R
import com.gprayer.app.core.Formats
import com.gprayer.app.core.LocaleHelper
import com.gprayer.app.core.Prefs
import com.gprayer.app.core.TimesRepository
import com.gprayer.app.ui.CityPickerActivity
import com.gprayer.app.ui.MainActivity
import java.time.ZonedDateTime

/**
 * ودجت واحد، مبني على RemoteViews مباشرة — مش صورة.
 *
 * السبب: التصميم القديم (٤ تصميمات + WidgetRenderer) كان بيرسم الكارت كله Bitmap
 * ويحطه في ImageView. المشغّلات بترفض صورة كبيرة، والرسم نفسه كان بيسقط فيسيب
 * «Tap to open this app» أو ودجت أسود. دلوقتي كل حاجة Views حقيقية: المشغّل بيعرضها
 * بنفسه، والعداد Chronometer بيعد لوحده من غير ما التطبيق يصحى كل دقيقة.
 */
object Widgets {

    val providers: List<Class<out PrayerWidgetProvider>> = listOf(PrayerWidgetProvider::class.java)

    fun render(context: Context, manager: AppWidgetManager, widgetId: Int) {
        try {
            manager.updateAppWidget(widgetId, build(context))
        } catch (t: Throwable) {
            // مفيش RemoteViews اتسلّمت: نسيب المحاولة الجاية (كل صلاة) تعيد الرسم.
        }
    }

    /** كل نصوص الودجت وألوانه وحالته، في مكان واحد. */
    private fun build(context: Context): RemoteViews {
        Prefs.init(context)
        val loc = LocaleHelper.localized(context)
        val night = (context.resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK) ==
            Configuration.UI_MODE_NIGHT_YES
        val views = RemoteViews(context.packageName, R.layout.widget_prayer)
        views.setInt(
            R.id.widget_root, "setBackgroundResource",
            if (night) R.drawable.widget_card_dark else R.drawable.widget_card_light
        )
        val gold = if (night) 0xFFE0BC77.toInt() else 0xFFC9A227.toInt()
        val wine = if (night) 0xFFF2EDE4.toInt() else 0xFF7B1E2B.toInt()
        val ink = if (night) 0xFFF2EDE4.toInt() else 0xFF1E1A16.toInt()
        val muted = if (night) 0xFFB6AC9E.toInt() else 0xFF6B6257.toInt()
        views.setTextColor(R.id.widget_current, muted)
        views.setTextColor(R.id.widget_next_label, gold)
        views.setTextColor(R.id.widget_next_name, wine)
        views.setTextColor(R.id.widget_next_time, ink)
        views.setTextColor(R.id.widget_countdown, gold)
        views.setTextColor(R.id.widget_message, muted)

        if (!canRenderTimes(context)) {
            // «البيانات مش جاهزة» حالة واضحة، مش ودجت ميت: نصّين مختلفين لسببين مختلفين.
            val needsPlace = !Prefs.isPlaceConfigured()
            hideAll(views)
            views.setViewVisibility(R.id.widget_message, View.VISIBLE)
            views.setTextViewText(
                R.id.widget_message,
                loc.getString(if (needsPlace) R.string.widget_not_ready_place else R.string.widget_need_refresh)
            )
            views.setOnClickPendingIntent(
                R.id.widget_root,
                if (needsPlace) openPlaceStep(context) else openApp(context)
            )
            return views
        }

        val now = ZonedDateTime.now(Prefs.zone())
        val next = TimesRepository.next(now)
        val current = runCatching { TimesRepository.current(now) }.getOrNull()

        views.setViewVisibility(R.id.widget_message, View.GONE)
        views.setViewVisibility(R.id.widget_next_label, View.VISIBLE)
        views.setViewVisibility(R.id.widget_next_name, View.VISIBLE)
        views.setViewVisibility(R.id.widget_next_time, View.VISIBLE)
        views.setTextViewText(R.id.widget_next_label, loc.getString(R.string.next_prayer))
        views.setTextViewText(R.id.widget_next_name, loc.getString(next.prayer.labelRes))
        views.setTextViewText(R.id.widget_next_time, Formats.time(next.at, context))

        val currentTime = current?.let { runCatching { TimesRepository.today(now).atOrNull(it) }.getOrNull() }
        if (current != null && currentTime != null) {
            views.setViewVisibility(R.id.widget_current, View.VISIBLE)
            views.setTextViewText(
                R.id.widget_current,
                loc.getString(current.labelRes) + " · " + Formats.time(currentTime, context)
            )
        } else {
            views.setViewVisibility(R.id.widget_current, View.GONE)
        }

        val remaining = next.at.toInstant().toEpochMilli() - System.currentTimeMillis()
        if (remaining > 0) {
            views.setViewVisibility(R.id.widget_countdown, View.VISIBLE)
            views.setChronometerCountDown(R.id.widget_countdown, true)
            views.setChronometer(
                R.id.widget_countdown,
                SystemClock.elapsedRealtime() + remaining,
                "%s",
                true
            )
        } else {
            views.setViewVisibility(R.id.widget_countdown, View.GONE)
        }
        views.setOnClickPendingIntent(R.id.widget_root, openApp(context))
        return views
    }

    private fun hideAll(views: RemoteViews) {
        for (id in intArrayOf(
            R.id.widget_current, R.id.widget_next_label,
            R.id.widget_next_name, R.id.widget_next_time, R.id.widget_countdown
        )) {
            views.setViewVisibility(id, View.GONE)
        }
    }

    /**
     * بوابة الودجت: مكان متحدد + منطقة محفوظة مطابقة + وقت جاي معقول.
     * أي شرط يسقط → الحالة الواضحة، مش رقم محسوب بمنطقة غلط.
     */
    internal fun canRenderTimes(context: Context): Boolean {
        Prefs.init(context)
        if (!Prefs.widgetPlaceReady()) return false
        val zone = runCatching { Prefs.zone() }.getOrNull() ?: return false
        val next = runCatching { TimesRepository.next(ZonedDateTime.now(zone)) }.getOrNull() ?: return false
        val now = ZonedDateTime.now(zone)
        return next.at.plusHours(2).isAfter(now)
    }

    /** المكان اتغير: نثبّت المنطقة ونبعت تحديث فوري لكل نسخ الودجت. */
    fun placeChanged(context: Context) {
        Prefs.init(context)
        Prefs.rememberPlaceZone()
        refreshAll(context)
    }

    fun refreshAll(context: Context) {
        Prefs.init(context)
        val manager = AppWidgetManager.getInstance(context) ?: return
        val ids = manager.getAppWidgetIds(ComponentName(context, PrayerWidgetProvider::class.java)) ?: return
        for (id in ids) render(context, manager, id)
    }

    fun hasAny(context: Context): Boolean {
        val manager = AppWidgetManager.getInstance(context) ?: return false
        val ids = manager.getAppWidgetIds(ComponentName(context, PrayerWidgetProvider::class.java))
        return ids != null && ids.isNotEmpty()
    }

    fun openApp(context: Context): PendingIntent {
        val intent = Intent(context, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
        }
        val flags = PendingIntent.FLAG_UPDATE_CURRENT or
            (if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) PendingIntent.FLAG_IMMUTABLE else 0)
        return PendingIntent.getActivity(context, 10, intent, flags)
    }

    /** ضغطة الودجت بلا مكان: تفتح خطوة المكان مباشرة، مش الشاشة الرئيسية. */
    private fun openPlaceStep(context: Context): PendingIntent {
        val intent = Intent(context, CityPickerActivity::class.java).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
        }
        var flags = PendingIntent.FLAG_UPDATE_CURRENT
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) flags = flags or PendingIntent.FLAG_IMMUTABLE
        return PendingIntent.getActivity(context, 9101, intent, flags)
    }
}
