package com.gprayer.app.ui

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.drawable.Icon
import android.service.quicksettings.Tile
import android.service.quicksettings.TileService
import com.gprayer.app.R
import com.gprayer.app.core.CountdownNotification
import com.gprayer.app.core.HifzDigits
import com.gprayer.app.core.Prefs
import com.gprayer.app.core.TimesRepository
import com.gprayer.app.notify.PrayerAlarmScheduler

/**
 * The Quick Settings tile: the next prayer and what is left until it, and a tap that turns
 * the adhan alerts on or off - that toggle and nothing else.
 *
 * The tile has one colour; the system paints it. The glyph is drawn into a bitmap rather
 * than shipped as an asset, so the tile needs no new drawable to keep in step with the theme.
 *
 * SPEC: day 2 - a tile for the adhan and the countdown, no full screen intent anywhere.
 */
class CountdownTileService : TileService() {

    override fun onStartListening() {
        super.onStartListening()
        update()
    }

    override fun onClick() {
        super.onClick()
        val now = !Prefs.adhanEnabled
        Prefs.adhanEnabled = now
        PrayerAlarmScheduler.reschedule(this)
        CountdownNotification.refresh(this)
        update()
        android.widget.Toast.makeText(
            this,
            com.gprayer.app.core.LocaleHelper.localized(this)
                .getString(if (now) R.string.hifz_tile_adhan_on else R.string.hifz_tile_adhan_off),
            android.widget.Toast.LENGTH_SHORT
        ).show()
    }

    private fun update() {
        val tile = qsTile ?: return
        Prefs.init(this)
        // لغة التطبيق المختارة، مش لغة نظام الموبايل.
        val loc = com.gprayer.app.core.LocaleHelper.localized(this)
        val next = try {
            TimesRepository.next()
        } catch (e: Exception) {
            null
        }
        if (next == null) {
            tile.state = Tile.STATE_UNAVAILABLE
            tile.label = loc.getString(R.string.hifz_tile_label)
            tile.updateTile()
            return
        }
        val prayer = loc.getString(next.prayer.labelRes)
        tile.label = loc.getString(
            R.string.hifz_tile_sub,
            prayer,
            CountdownNotification.remainingText(this)
        )
        tile.state = if (Prefs.adhanEnabled) Tile.STATE_ACTIVE else Tile.STATE_INACTIVE
        tile.contentDescription = loc.getString(
            if (Prefs.adhanEnabled) R.string.hifz_tile_adhan_on else R.string.hifz_tile_adhan_off
        )
        tile.icon = Icon.createWithBitmap(glyph(this))
        tile.updateTile()
    }

    /** A 24dp clock with a dome over it, drawn at the density the tile asks for. */
    private fun glyph(context: Context): Bitmap {
        val size = (24 * context.resources.displayMetrics.density).toInt().coerceAtLeast(24)
        val bitmap = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bitmap)
        val stroke = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            strokeWidth = size / 12f
            color = 0xFF000000.toInt()
            strokeCap = Paint.Cap.ROUND
        }
        val fill = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.FILL
            color = 0xFF000000.toInt()
        }
        val inset = size * 0.16f
        val box = RectF(inset, inset, size - inset, size - inset)
        canvas.drawArc(box, 0f, 360f, false, stroke)
        // Hands: twelve to three, the way a clock reads at a quarter past.
        canvas.drawLine(size / 2f, size / 2f, size / 2f, inset + size * 0.16f, stroke)
        canvas.drawLine(size / 2f, size / 2f, size - inset - size * 0.14f, size / 2f, stroke)
        canvas.drawCircle(size / 2f, size / 2f, size * 0.045f, fill)
        return bitmap
    }
}
