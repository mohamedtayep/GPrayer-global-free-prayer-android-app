package com.gprayer.app.core

import android.content.Context
import java.time.ZonedDateTime

/**
 * SPEC: the user's request (19 Dec) - «تلقائي» means after maghrib, not after the phone's own
 * idea of night. The app already works out fajr and maghrib for this place, offline, so the
 * switch reads those two times and nothing else; no network, no sensor, no system setting.
 */
object DayNight {

    /** True from maghrib until fajr, false from fajr until maghrib. */
    fun isNight(context: Context, now: ZonedDateTime = ZonedDateTime.now(Prefs.zone())): Boolean {
        val times = try {
            TimesRepository.day(now.toLocalDate())
        } catch (e: Exception) {
            return byClock(now)
        }
        val fajr = times.atOrNull(Prayer.FAJR) ?: return byClock(now)
        val maghrib = times.atOrNull(Prayer.MAGHRIB) ?: return byClock(now)
        // After midnight the fajr that matters is today's, which is still ahead: one comparison
        // each side of the night covers both halves.
        return !now.isBefore(maghrib) || now.isBefore(fajr)
    }

    /**
     * The theme in force: the reader's own pick, or the automatic one when it is on. Both the
     * activity's style and [Palette] read this, so the colours and the style can never disagree.
     */
    fun theme(context: Context): AppTheme = when {
        !Prefs.autoNight -> Prefs.theme
        isNight(context) -> AppTheme.DARK
        else -> AppTheme.WHITE
    }

    /** A polar day has no maghrib at all: six in the evening until six in the morning still reads right. */
    private fun byClock(now: ZonedDateTime): Boolean = now.hour >= 18 || now.hour < 6
}
