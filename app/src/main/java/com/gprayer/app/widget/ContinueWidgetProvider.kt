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
import com.gprayer.app.core.Digits
import com.gprayer.app.core.LocaleHelper
import com.gprayer.app.core.Palette
import com.gprayer.app.core.Prefs
import com.gprayer.app.core.QuranMeta
import com.gprayer.app.core.QuranPages
import com.gprayer.app.core.ReadingPosition
import com.gprayer.app.ui.QuranReaderActivity

/**
 * SPEC: the user's request (19 Dec) - «أكمل قراءتك»: the page the reader stopped on, and one
 * tap that opens it.
 *
 * It is a plain RemoteViews card, not a drawn bitmap: three lines of text that the app rewrites
 * whenever the position moves ([refreshAll], called by the reader). Nothing here reaches the
 * network and nothing needs a permission the app did not already hold.
 *
 * It is deliberately not in [Widgets.providers]: that list is the prayer card's renderer, and
 * this widget shows a different thing.
 */
class ContinueWidgetProvider : AppWidgetProvider() {

    override fun onUpdate(context: Context, manager: AppWidgetManager, appWidgetIds: IntArray) {
        Prefs.init(context)
        for (id in appWidgetIds) render(context, manager, id)
    }

    companion object {

        private const val REQUEST = 9100

        /** Redraws every placed copy. The reader calls this when the position moves. */
        fun refreshAll(context: Context) {
            try {
                Prefs.init(context)
                val manager = AppWidgetManager.getInstance(context) ?: return
                val ids = manager.getAppWidgetIds(
                    ComponentName(context, ContinueWidgetProvider::class.java)
                )
                if (ids == null || ids.isEmpty()) return
                for (id in ids) render(context, manager, id)
            } catch (e: Exception) {
                // A widget that cannot be redrawn keeps the card it already shows.
            }
        }

        private fun render(context: Context, manager: AppWidgetManager, widgetId: Int) {
            try {
                // SPEC: the card speaks the app's language, never the phone's. An Arabic
                // interface on an English phone was reading «Continue your reading» and
                // «Page 123» beside «البقرة»: one card in two languages.
                val localized = LocaleHelper.localized(context)
                val palette = Palette.of(context)
                val spot = ReadingPosition.get(context)
                val page = spot?.page?.takeIf { it in 1..QuranPages.PAGE_COUNT }
                    ?: Prefs.quranLastPage.takeIf { it in 2..QuranPages.PAGE_COUNT }

                val views = RemoteViews(context.packageName, R.layout.widget_continue)
                views.setTextViewText(R.id.continueTitle, localized.getString(R.string.continue_widget_name))
                views.setTextColor(R.id.continueTitle, palette.gold)
                views.setInt(R.id.continueRoot, "setBackgroundColor", palette.card)

                if (page == null) {
                    // Nothing to carry on from yet. Saying «صفحة ١» would be a wrong page, so
                    // the card says the mushaf has not been opened and opens it at the start.
                    views.setTextViewText(
                        R.id.continuePage,
                        localized.getString(R.string.continue_widget_empty)
                    )
                    views.setTextViewTextSize(R.id.continuePage, TypedValue.COMPLEX_UNIT_SP, 13f)
                    views.setTextColor(R.id.continuePage, palette.muted)
                    views.setViewVisibility(R.id.continueSurah, View.GONE)
                    views.setOnClickPendingIntent(R.id.continueRoot, open(context, 1))
                } else {
                    val surah = spot?.surah?.takeIf { it in 1..QuranMeta.SURAH_COUNT }
                        ?: Prefs.continueSurah.takeIf { it in 1..QuranMeta.SURAH_COUNT }
                        ?: runCatching { QuranPages.surahOfPage(context, page) }.getOrDefault(1)
                    views.setTextViewText(
                        R.id.continuePage,
                        localized.getString(R.string.index_mark_meta, Digits.of(page))
                    )
                    views.setTextViewTextSize(R.id.continuePage, TypedValue.COMPLEX_UNIT_SP, 26f)
                    views.setTextColor(R.id.continuePage, palette.text)
                    views.setTextViewText(R.id.continueSurah, QuranMeta.name(surah))
                    views.setTextColor(R.id.continueSurah, palette.muted)
                    views.setViewVisibility(R.id.continueSurah, View.VISIBLE)
                    views.setOnClickPendingIntent(R.id.continueRoot, open(context, page))
                }
                manager.updateAppWidget(widgetId, views)
            } catch (e: Exception) {
                // A launcher that refuses the update keeps the card it already has.
            }
        }

        private fun open(context: Context, page: Int): PendingIntent {
            val intent = Intent(context, QuranReaderActivity::class.java).apply {
                putExtra(QuranReaderActivity.EXTRA_PAGE, page)
                flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
            }
            var flags = PendingIntent.FLAG_UPDATE_CURRENT
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) flags = flags or PendingIntent.FLAG_IMMUTABLE
            return PendingIntent.getActivity(context, REQUEST, intent, flags)
        }
    }
}
