package com.gprayer.app.widget

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.os.Build
import android.util.TypedValue
import android.view.View
import android.widget.RemoteViews
import com.gprayer.app.R
import com.gprayer.app.core.DailyAyah
import com.gprayer.app.core.Digits
import com.gprayer.app.core.LocaleHelper
import com.gprayer.app.core.Palette
import com.gprayer.app.core.Prefs
import com.gprayer.app.core.QuranMeta
import com.gprayer.app.ui.QuranReaderActivity
import java.time.LocalDate

/**
 * SPEC: the user's request (19 Dec) - «آية اليوم» on the launcher.
 *
 * It is the same ayah the home card and the daily notification carry ([DailyAyah]): one pick by
 * date, the same Uthmani text, the same basmala trimming. The card speaks the app's language,
 * and its colours come from [Palette] so it follows the theme, «تلقائي» included.
 *
 * The mushaf text is a big bundled file, so the first read never happens on the launcher's
 * thread: the card shows the empty line, reads in the background, then redraws itself.
 *
 * It is deliberately not in [Widgets.providers]: that list is the prayer card's renderer.
 */
class AyahWidgetProvider : AppWidgetProvider() {

    override fun onUpdate(context: Context, manager: AppWidgetManager, appWidgetIds: IntArray) {
        Prefs.init(context)
        for (id in appWidgetIds) render(context, manager, id)
    }

    override fun onReceive(context: Context, intent: Intent) {
        super.onReceive(context, intent)
        // A new date means a new ayah; the launcher's own update period is far too slow for that.
        when (intent.action) {
            Intent.ACTION_DATE_CHANGED, Intent.ACTION_TIME_CHANGED, Intent.ACTION_TIMEZONE_CHANGED ->
                refreshAll(context)
        }
    }

    companion object {

        private const val REQUEST = 9101

        /** Redraws every placed copy, and reads the day's ayah first if it is not in memory yet. */
        fun refreshAll(context: Context) {
            try {
                Prefs.init(context)
                val manager = AppWidgetManager.getInstance(context) ?: return
                val ids = manager.getAppWidgetIds(ComponentName(context, AyahWidgetProvider::class.java))
                if (ids == null || ids.isEmpty()) return
                val app = context.applicationContext
                if (DailyAyah.peek(LocalDate.now(Prefs.zone())) == null) {
                    // The read costs more than a broadcast should: draw what we have, then redraw.
                    for (id in ids) render(context, manager, id)
                    Thread {
                        try {
                            DailyAyah.get(app, LocalDate.now(Prefs.zone()))
                        } catch (e: Exception) {
                            // No text means the empty line stays; the next date change tries again.
                        }
                        drawAll(app)
                    }.apply { isDaemon = true }.start()
                    return
                }
                for (id in ids) render(context, manager, id)
            } catch (e: Exception) {
                // A widget that cannot be redrawn keeps the card it already shows.
            }
        }

        private fun drawAll(context: Context) {
            try {
                val manager = AppWidgetManager.getInstance(context) ?: return
                val ids = manager.getAppWidgetIds(ComponentName(context, AyahWidgetProvider::class.java))
                if (ids == null || ids.isEmpty()) return
                for (id in ids) render(context, manager, id)
            } catch (e: Exception) {
                // A launcher that refuses the update keeps the card it already has.
            }
        }

        private fun render(context: Context, manager: AppWidgetManager, widgetId: Int) {
            try {
                val localized = LocaleHelper.localized(context)
                val palette = Palette.of(context)
                val today = LocalDate.now(Prefs.zone())
                val verse = DailyAyah.peek(today)

                val views = RemoteViews(context.packageName, R.layout.widget_ayah)
                views.setTextViewText(R.id.ayahWidgetTitle, localized.getString(R.string.daily_ayah_title))
                views.setTextColor(R.id.ayahWidgetTitle, palette.gold)
                views.setInt(R.id.ayahWidgetRoot, "setBackgroundColor", palette.card)

                if (verse == null) {
                    // Nothing read yet: say so in one quiet line instead of an empty box.
                    views.setTextViewText(R.id.ayahWidgetText, localized.getString(R.string.ayah_widget_empty))
                    views.setTextViewTextSize(R.id.ayahWidgetText, TypedValue.COMPLEX_UNIT_SP, 12f)
                    views.setTextColor(R.id.ayahWidgetText, palette.muted)
                    views.setViewVisibility(R.id.ayahWidgetRef, View.GONE)
                    views.setOnClickPendingIntent(R.id.ayahWidgetRoot, openApp(context))
                } else {
                    views.setTextViewText(R.id.ayahWidgetText, verse.text)
                    views.setTextViewTextSize(R.id.ayahWidgetText, TypedValue.COMPLEX_UNIT_SP, 15f)
                    views.setTextColor(R.id.ayahWidgetText, palette.text)
                    views.setTextViewText(
                        R.id.ayahWidgetRef,
                        localized.getString(
                            R.string.ayah_card_ref,
                            QuranMeta.name(verse.surah),
                            Digits.of(verse.ayah)
                        )
                    )
                    views.setTextColor(R.id.ayahWidgetRef, palette.muted)
                    views.setViewVisibility(R.id.ayahWidgetRef, View.VISIBLE)
                    views.setOnClickPendingIntent(R.id.ayahWidgetRoot, openVerse(context, verse.surah, verse.ayah))
                }
                manager.updateAppWidget(widgetId, views)
            } catch (e: Exception) {
                // A launcher that refuses the update keeps the card it already has.
            }
        }

        private fun openVerse(context: Context, surah: Int, ayah: Int): PendingIntent {
            val intent = Intent(context, QuranReaderActivity::class.java).apply {
                putExtra(QuranReaderActivity.EXTRA_SURAH, surah)
                putExtra(QuranReaderActivity.EXTRA_AYAH, ayah)
                flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
            }
            var flags = PendingIntent.FLAG_UPDATE_CURRENT
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) flags = flags or PendingIntent.FLAG_IMMUTABLE
            return PendingIntent.getActivity(context, REQUEST, intent, flags)
        }

        /** The empty card opens the app itself: there is no verse to point at yet. */
        private fun openApp(context: Context): PendingIntent {
            val intent = Intent(context, com.gprayer.app.ui.MainActivity::class.java).apply {
                flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
            }
            var flags = PendingIntent.FLAG_UPDATE_CURRENT
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) flags = flags or PendingIntent.FLAG_IMMUTABLE
            return PendingIntent.getActivity(context, REQUEST + 1, intent, flags)
        }
    }
}
