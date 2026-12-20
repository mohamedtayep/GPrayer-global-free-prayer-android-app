package com.gprayer.app.ui.views

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.RectF
import android.graphics.drawable.Drawable
import androidx.core.content.ContextCompat
import androidx.core.graphics.drawable.DrawableCompat
import com.gprayer.app.R

/**
 * SPEC (spec-page-styles): the printed page's own frame, 9-slice, at the printed band.
 *
 * The pieces are traced from the Madinah mumtaza page: one corner (343 x 240 px of the source
 * page), one horizontal repeat unit (209 x 206) and one vertical unit (206 x 216), with the
 * printed band measuring 206 px. So one band of 55dp means sc = 55 / 206, and the pieces are
 * 91.6 x 64.1dp, 55.8 x 55.0dp and 55.0 x 57.7dp. The pieces are never trimmed or cropped: their
 * own transparent margin is part of the print's inner edge, and cutting it puts a step there.
 *
 * Corners are the same piece mirrored on x, y and both. The edges repeat a whole number of units
 * between the corners, each unit scaled to (gap / count) so the run lands exactly on the corner.
 * The frame is the same on every page, so it is rasterised once into a Bitmap and reused until
 * the size or the palette changes. Night draws the same geometry in the one gold tint.
 */
object MushafFrame {

    /**
     * SPEC (the reference the user sent, measured on a 622 x 917 page): every part of the frame
     * is a share of the page's own width, not a dp count, so the page keeps its shape on any
     * screen. The band is 43/622 of the width; the corner and edge pieces are the measured
     * multiples of it.
     */
    const val BAND_RATIO = 0.077f
    private const val CORNER_RATIO = 1.63f
    private const val EDGE_H_RATIO = 1.54f
    private const val EDGE_V_RATIO = 1.58f

    /** The band in pixels for a sheet of this width. */
    fun bandOf(width: Float): Float = BAND_RATIO * width

    /** The frame's own gold on the night page. */
    const val NIGHT_TINT = 0xFFD6B45C.toInt()

    private var cache: Bitmap? = null
    private var cacheKey = ""

    fun draw(canvas: Canvas, context: Context, sheet: RectF, night: Boolean, paper: Int, density: Float) {
        val w = sheet.width().toInt()
        val h = sheet.height().toInt()
        if (w < 120 || h < 120) return
        val key = "$w x $h ${if (night) 1 else 0} ${Integer.toHexString(paper)} $density"
        var bmp = cache
        if (bmp == null || cacheKey != key) {
            bmp = compose(context, w, h, night, paper, density)
            cache = bmp
            cacheKey = key
        }
        canvas.drawBitmap(bmp, sheet.left, sheet.top, null)
    }

    fun clear() {
        cache = null
        cacheKey = ""
    }

    private fun compose(context: Context, w: Int, h: Int, night: Boolean, paper: Int, density: Float): Bitmap {
        val bmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        val c = Canvas(bmp)
        c.drawColor(paper)
        val band = bandOf(w.toFloat())
        // Each piece has its own night art, so nothing is tinted: the design's night palette is
        // already in the file.
        val corner = piece(context, if (night) R.drawable.ic_ksu_corner_night else R.drawable.ic_ksu_corner, false) ?: return bmp
        val edgeH = piece(context, if (night) R.drawable.ic_ksu_edge_h_night else R.drawable.ic_ksu_edge_h, false) ?: return bmp
        val edgeV = piece(context, if (night) R.drawable.ic_ksu_edge_v_night else R.drawable.ic_ksu_edge_v, false) ?: return bmp
        // The design's own unit is 69 of the page's width and the band here is 77, so every
        // piece is drawn at the band's size: the corner is one band square, an edge is one band
        // long, and the paper is what the band leaves.
        fun draw(d: android.graphics.drawable.Drawable, x: Float, y: Float, ww: Float, hh: Float,
                 flipX: Boolean, flipY: Boolean) {
            c.save()
            c.translate(x + if (flipX) ww else 0f, y + if (flipY) hh else 0f)
            c.scale(if (flipX) -1f else 1f, if (flipY) -1f else 1f)
            d.setBounds(0, 0, Math.round(ww), Math.round(hh))
            d.draw(c)
            c.restore()
        }
        // The four corners, mirrored so the ornament runs the same way round the page.
        draw(corner, 0f, 0f, band, band, false, false)
        draw(corner, w - band, 0f, band, band, true, false)
        draw(corner, 0f, h - band, band, band, false, true)
        draw(corner, w - band, h - band, band, band, true, true)
        // The edges repeat between the corners: one band each, no vertical lines of their own.
        val innerW = w - 2f * band
        val across = Math.max(1, Math.round(innerW / band))
        val unitW = innerW / across
        for (i in 0 until across) {
            val x = band + i * unitW
            draw(edgeH, x, 0f, unitW, band, false, false)
            draw(edgeH, x, h - band, unitW, band, false, true)
        }
        val innerH = h - 2f * band
        val down = Math.max(1, Math.round(innerH / band))
        val unitH = innerH / down
        for (i in 0 until down) {
            val y = band + i * unitH
            draw(edgeV, 0f, y, band, unitH, false, false)
            draw(edgeV, w - band, y, band, unitH, true, false)
        }
        return bmp
    }

    private fun piece(context: Context, id: Int, night: Boolean): Drawable? {
        val d = ContextCompat.getDrawable(context, id)?.mutate() ?: return null
        if (!night) return d
        val wrapped = DrawableCompat.wrap(d)
        DrawableCompat.setTint(wrapped, NIGHT_TINT)
        return wrapped
    }
}
