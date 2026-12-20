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
    const val BAND_RATIO = 0.0691f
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
        // Day art carries its own cream plate, so the paper behind it is the same cream.
        c.drawColor(paper)
        if (night) {
            // SPEC: night is mono only - the five-ink art glares and its dark linework vanishes.
            // The mono frame is the same geometry in the one gold, drawn whole into the sheet.
            val mono = ContextCompat.getDrawable(context, R.drawable.ic_mushaf_frame_night)
            if (mono != null) {
                mono.setBounds(0, 0, w, h)
                mono.draw(c)
                return bmp
            }
        }
        val corner = piece(context, R.drawable.ic_mushaf_corner, night)
        val edgeH = piece(context, R.drawable.ic_mushaf_edge_h, night)
        val edgeV = piece(context, R.drawable.ic_mushaf_edge_v, night)

        val band = bandOf(w.toFloat())
        val cw = CORNER_RATIO * band
        val ch = CORNER_RATIO * band
        if (cw * 2f >= w || ch * 2f >= h) return bmp

        if (edgeH != null) {
            val gap = w - 2f * cw
            val count = Math.max(1, Math.round(gap / (EDGE_H_RATIO * band)))
            val unit = gap / count
            val uh = (EDGE_H_RATIO * band).toInt()
            for (i in 0 until count) {
                val x = cw + i * unit
                edgeH.setBounds(x.toInt(), 0, Math.round(x + unit), uh)
                c.save(); edgeH.draw(c); c.restore()
                c.save(); c.translate(0f, h.toFloat()); c.scale(1f, -1f)
                edgeH.setBounds(x.toInt(), 0, Math.round(x + unit), uh)
                edgeH.draw(c); c.restore()
            }
        }

        if (edgeV != null) {
            val gap = h - 2f * ch
            val count = Math.max(1, Math.round(gap / (EDGE_V_RATIO * band)))
            val unit = gap / count
            val uw = band.toInt()
            for (i in 0 until count) {
                val y = ch + i * unit
                edgeV.setBounds(0, y.toInt(), uw, Math.round(y + unit))
                c.save(); edgeV.draw(c); c.restore()
                c.save(); c.translate(w.toFloat(), 0f); c.scale(-1f, 1f)
                edgeV.setBounds(0, y.toInt(), uw, Math.round(y + unit))
                edgeV.draw(c); c.restore()
            }
        }

        // The corners go on last, over the seams.
        if (corner != null) {
            val bw = cw.toInt()
            val bh = ch.toInt()
            corner.setBounds(0, 0, bw, bh)
            c.save(); corner.draw(c); c.restore()
            c.save(); c.translate(w.toFloat(), 0f); c.scale(-1f, 1f)
            corner.setBounds(0, 0, bw, bh); corner.draw(c); c.restore()
            c.save(); c.translate(0f, h.toFloat()); c.scale(1f, -1f)
            corner.setBounds(0, 0, bw, bh); corner.draw(c); c.restore()
            c.save(); c.translate(w.toFloat(), h.toFloat()); c.scale(-1f, -1f)
            corner.setBounds(0, 0, bw, bh); corner.draw(c); c.restore()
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
