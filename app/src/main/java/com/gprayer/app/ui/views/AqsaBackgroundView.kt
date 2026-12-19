package com.gprayer.app.ui.views

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.graphics.Shader
import android.util.AttributeSet
import android.view.View
import com.gprayer.app.R
import com.gprayer.app.core.Palette

/**
 * SPEC: the user's decision (19 Dec) — the Al-Aqsa photo runs edge to edge behind the whole
 * times screen, from the status bar down behind the bottom bar, and the blocks of the screen
 * float on it as glass.
 *
 * The frost is a pre-rendered bitmap, not a live backdrop blur. Android only exposes a backdrop
 * blur from API 31 and this app runs from 26, so the pane is filled from a quarter-size copy of
 * the same photo that was blurred once at build time: every version, 26 or 35, renders the same
 * way, and nothing has to fall back. The tint (22% day, 26% night) is what holds the text
 * contrast; the blur only carries the photo's colour through the pane.
 *
 * The panes are registered from the activity and drawn here, behind the content, so the layout
 * keeps its own order and no view has to sit above another.
 */
class AqsaBackgroundView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null,
    defStyle: Int = 0
) : View(context, attrs, defStyle) {

    private class Pane(
        val target: View,
        val radiusDp: Float,
        val tintAlpha: Int,
        val veilAlpha: Int
    )

    private val panes = ArrayList<Pane>()
    private var palette: Palette = Palette.of(context)
    private var night: Boolean = palette.night

    private var photo: Bitmap? = null
    private var frost: Bitmap? = null

    private val photoPaint = Paint(Paint.FILTER_BITMAP_FLAG or Paint.DITHER_FLAG)
    private val frostPaint = Paint(Paint.FILTER_BITMAP_FLAG or Paint.DITHER_FLAG)
    private val edgePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = dp(1f)
    }
    private val lightPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = dp(1f)
        strokeCap = Paint.Cap.ROUND
    }
    private val photoMatrix = Matrix()
    private val frostMatrix = Matrix()
    private val paneRect = RectF()
    private val panePath = Path()
    private val location = IntArray(2)
    private val origin = IntArray(2)

    /** A pane that scrolls or grows moves its glass with it. */
    private val paneListener = OnLayoutChangeListener { _, _, _, _, _, _, _, _, _ -> invalidate() }

    init {
        loadBitmaps()
    }

    fun bindPalette(value: Palette) {
        palette = value
        if (night != value.night) {
            night = value.night
            loadBitmaps()
        }
        invalidate()
    }

    /**
     * Registers a view whose rectangle the glass is drawn into. [tintAlpha] and [veilAlpha] are
     * the measured values: 56/12 by day, 66/18 by night, so the ink keeps its contrast over
     * whatever part of the photo sits behind the pane.
     */
    fun attachPane(target: View, radiusDp: Float = 28f, tintAlpha: Int = -1, veilAlpha: Int = -1) {
        val tint = if (tintAlpha >= 0) tintAlpha else if (night) 66 else 56
        val veil = if (veilAlpha >= 0) veilAlpha else if (night) 18 else 12
        panes.add(Pane(target, radiusDp, tint, veil))
        target.addOnLayoutChangeListener(paneListener)
        invalidate()
    }

    private fun loadBitmaps() {
        photo = decode(if (night) R.drawable.aqsa_bg_night else R.drawable.aqsa_bg_day)
        frost = decode(if (night) R.drawable.aqsa_bg_night_blur else R.drawable.aqsa_bg_day_blur)
    }

    private fun decode(id: Int): Bitmap? {
        val options = BitmapFactory.Options().apply { inScaled = false }
        return try {
            BitmapFactory.decodeResource(resources, id, options)
        } catch (t: Throwable) {
            null
        }
    }

    override fun onDraw(canvas: Canvas) {
        val widthF = width.toFloat()
        val heightF = height.toFloat()
        if (widthF <= 0f || heightF <= 0f) return

        val sharp = photo ?: return
        photoMatrix.reset()
        val scale = maxOf(widthF / sharp.width, heightF / sharp.height)
        photoMatrix.setScale(scale, scale)
        // Anchored to the bottom: a taller screen gives up sky, never the mosque.
        photoMatrix.postTranslate((widthF - sharp.width * scale) / 2f, heightF - sharp.height * scale)
        canvas.drawBitmap(sharp, photoMatrix, photoPaint)

        val soft = frost ?: return
        frostMatrix.reset()
        val frostScale = maxOf(widthF / soft.width, heightF / soft.height)
        frostMatrix.setScale(frostScale, frostScale)
        frostMatrix.postTranslate(
            (widthF - soft.width * frostScale) / 2f,
            heightF - soft.height * frostScale
        )

        getLocationInWindow(origin)
        for (pane in panes) {
            val target = pane.target
            if (target.visibility != VISIBLE || target.width <= 0 || target.height <= 0) continue
            target.getLocationInWindow(location)
            paneRect.set(
                (location[0] - origin[0]).toFloat(),
                (location[1] - origin[1]).toFloat(),
                (location[0] - origin[0] + target.width).toFloat(),
                (location[1] - origin[1] + target.height).toFloat()
            )
            if (!paneRect.intersect(0f, 0f, widthF, heightF)) continue
            drawPane(canvas, paneRect, pane)
        }
    }

    private fun drawPane(canvas: Canvas, rect: RectF, pane: Pane) {
        val radius = dp(pane.radiusDp)
        panePath.reset()
        panePath.addRoundRect(rect, radius, radius, Path.Direction.CW)
        canvas.save()
        canvas.clipPath(panePath)
        frost?.let { canvas.drawBitmap(it, frostMatrix, frostPaint) }
        canvas.drawColor(
            Color.argb(
                pane.tintAlpha,
                Color.red(palette.card),
                Color.green(palette.card),
                Color.blue(palette.card)
            )
        )
        if (pane.veilAlpha > 0) canvas.drawColor(Color.argb(pane.veilAlpha, 255, 255, 255))
        canvas.restore()

        // The lit edge: one dp along the top, fading out before the corners.
        val inset = minOf(rect.width() * 0.30f, radius * 2.4f)
        if (rect.width() > inset * 2f) {
            lightPaint.shader = LinearGradient(
                rect.left + inset, 0f, rect.right - inset, 0f,
                intArrayOf(
                    0x00FFFFFF,
                    if (night) Color.argb(200, 232, 236, 230) else Color.argb(235, 255, 255, 255),
                    0x00FFFFFF
                ),
                floatArrayOf(0f, 0.5f, 1f),
                Shader.TileMode.CLAMP
            )
            canvas.drawLine(
                rect.left + inset, rect.top + dp(1f),
                rect.right - inset, rect.top + dp(1f),
                lightPaint
            )
            lightPaint.shader = null
        }

        // The hairline that keeps the pane's edge readable on any part of the photo.
        edgePaint.color = palette.gold
        edgePaint.alpha = if (night) 120 else 150
        canvas.drawRoundRect(rect, radius, radius, edgePaint)
    }

    private fun dp(value: Float): Float = value * resources.displayMetrics.density
}
