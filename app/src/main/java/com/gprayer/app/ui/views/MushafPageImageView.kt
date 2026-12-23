package com.gprayer.app.ui.views

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Rect
import android.graphics.RectF
import android.view.GestureDetector
import android.view.MotionEvent
import android.view.ScaleGestureDetector
import android.view.View
import com.gprayer.app.core.MushafImages
import com.gprayer.app.core.Palette
import java.io.File

/**
 * The printed page, drawn from its image.
 *
 * SPEC (محمد): «عرض صور صفحات المصحف المطبوعة … والتكبير، واللمس على الآية». The view fills the
 * screen with the page's own aspect, darkens it for the night reading, answers a pinch with a
 * zoom between 1x and 4x, and reports the verse under a tap through [onVerseTapped] once the
 * page's line boxes are known.
 */
class MushafPageImageView @JvmOverloads constructor(
    context: Context,
    attrs: android.util.AttributeSet? = null
) : View(context, attrs) {

    var palette: Palette? = null

    /** The page on screen; setting it loads the image from the page store. */
    var page: Int = 1
        set(value) {
            field = value.coerceIn(1, MushafImages.PAGE_COUNT)
            load()
        }

    /** Night reading: the paper is dimmed, the ink stays legible. */
    var night: Boolean = false
        set(value) {
            if (field != value) {
                field = value
                load()
            }
        }

    var zoom: Float = 1f
        private set

    /** Space kept clear at the top for the bars that slide in, so they never cover line one. */
    var topInset: Int = 0
        set(value) {
            field = value
            invalidate()
        }

    var bottomInset: Int = 0
        set(value) {
            field = value
            invalidate()
        }

    /** The printed page wears the Madinah frame: two rules, rosettes at the corners, motifs on the sides. */
    /** The frame's gold; null keeps the theme's own. */
    var frameColor: Int? = null
        set(value) {
            field = value
            invalidate()
        }

    var framed: Boolean = true
        set(value) {
            field = value
            invalidate()
        }

    /** Called with the verse at a tap, or 0 when the tap is not on a verse. */
    var onVerseTapped: ((surah: Int, ayah: Int) -> Unit)? = null

    private var bitmap: Bitmap? = null
    private val paint = Paint(Paint.FILTER_BITMAP_FLAG or Paint.ANTI_ALIAS_FLAG)
    private val rule = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE }
    private val fill = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL }
    private val pageRect = RectF()
    private val src = Rect()
    private val dim = Paint(Paint.ANTI_ALIAS_FLAG)
    private val dest = RectF()
    private var offsetY = 0f

    private val scaleDetector = ScaleGestureDetector(context, object : ScaleGestureDetector.SimpleOnScaleGestureListener() {
        override fun onScale(detector: ScaleGestureDetector): Boolean {
            zoom = (zoom * detector.scaleFactor).coerceIn(1f, 4f)
            invalidate()
            return true
        }
    })

    private val gestures = GestureDetector(context, object : GestureDetector.SimpleOnGestureListener() {
        override fun onSingleTapConfirmed(e: MotionEvent): Boolean {
            val p = pointAt(e.x, e.y) ?: return false
            return onPageTapped?.invoke(p) ?: false
        }

        override fun onScroll(e1: MotionEvent?, e2: MotionEvent, dx: Float, dy: Float): Boolean {
            if (zoom <= 1.02f) return false
            offsetY = (offsetY - dy).coerceIn(minOffset(), 0f)
            invalidate()
            return true
        }
    })

    /** A tap that is not a verse tap: the screen uses it to show or hide its bars. */
    var onPageTapped: ((Float) -> Boolean)? = null

    private fun load() {
        val f: File? = MushafImages.file(context, page)
        bitmap = if (f != null) BitmapFactory.decodeFile(f.absolutePath) else null
        if (bitmap == null) bitmap = bundlePage()
        offsetY = 0f
        zoom = 1f
        invalidate()
    }

    /** A test or a freshly downloaded page can hand the bitmap in directly. */
    fun setBitmap(b: Bitmap?) {
        bitmap = b
        offsetY = 0f
        zoom = 1f
        invalidate()
    }

    /** The copy that ships with the app: the dark sheet when the night reading is on. */
    fun bundlePage(): Bitmap? {
        val names = if (night) listOf("mushaf/p" + page + "dark.webp", "mushaf/p" + page + ".webp")
        else listOf("mushaf/p" + page + ".webp", "mushaf/p" + page + "dark.webp")
        for (name in names) {
            try {
                val b = context.assets.open(name).use { BitmapFactory.decodeStream(it) }
                if (b != null) return b
            } catch (e: Exception) {
                // try the next name
            }
        }
        return null
    }

    fun hasPage(): Boolean = bitmap != null

    /** A printed mushaf runs close to the paper's edge: a thin band on the sides. */
    private fun frameMargin(): Float =
        if (framed) maxOf(width * 0.013f, height * 0.016f) else 0f

    private fun layoutImage() {
        val b = bitmap ?: return
        val m = frameMargin()
        val availW = (width - 2 * m).coerceAtLeast(1f)
        val availH = (height - topInset - bottomInset - 2 * m).coerceAtLeast(1f)
        // fit the whole sheet inside the band: no line may be clipped at either end
        val sx = b.width * 0.030f
        val sy = b.height * 0.007f
        val contentW = b.width - 2 * sx
        val contentH = b.height - 2 * sy
        val byWidth = availW / contentW
        val byHeight = availH / contentH
        val scale = minOf(byWidth, byHeight) * 0.995f
        val w = contentW * scale
        val h = contentH * scale
        val left = (width - w) / 2f
        val top = topInset + m + (availH - h) / 2f + offsetY
        dest.set(left, top, left + w, top + h)
        src.set(sx.toInt(), sy.toInt(), (b.width - sx).toInt(), (b.height - sy).toInt())
    }

    private fun minOffset(): Float {
        if (bitmap == null) return 0f
        layoutImage()
        val overflow = dest.bottom - (height - bottomInset)
        return (-overflow).coerceAtMost(0f)
    }

    /** Where the finger is, as a fraction 0..1 down the page, or null when it is off the sheet. */
    private fun pointAt(x: Float, y: Float): Float? {
        if (bitmap == null) return null
        layoutImage()
        if (!dest.contains(x, y)) return null
        return ((y - dest.top) / dest.height()).coerceIn(0f, 1f)
    }

    override fun onDraw(canvas: Canvas) {
        val source = bitmap ?: return
        val b = source
        layoutImage()
        val m = frameMargin()
        pageRect.set(dest)
        pageRect.inset(-m * 0.55f, -m * 0.55f)
        if (framed) drawFrame(canvas, pageRect)
        if (zoom > 1.02f) {
            canvas.save()
            canvas.clipRect(dest)
            val cx = width / 2f
            canvas.scale(zoom, zoom, cx, height / 2f)
            canvas.drawBitmap(b, src, dest, paint)
            canvas.restore()
        } else {
            canvas.drawBitmap(b, src, dest, paint)
        }
        if (night) {
            // no colour work at all: the printed sheet itself, with the light turned down
            dim.color = Color.argb(56, 0, 0, 0)
            canvas.drawRect(dest, dim)
        }
    }

    /**
     * The Madinah frame: an outer rule, an inner rule, a rosette at each corner and a diamond on
     * each side. Drawn, not baked into the page, so it takes the theme's gold in day and night.
     */
    private fun drawFrame(canvas: Canvas, r: RectF) {
        val gold = frameColor ?: palette?.gold ?: 0xFFB08D57.toInt()
        val unit = r.width() * 0.016f

        fill.color = gold
        fill.alpha = 26
        canvas.drawRect(r, fill)
        fill.alpha = 255

        rule.color = gold
        rule.strokeWidth = unit * 0.30f
        canvas.drawRect(r, rule)

        val inner = RectF(r)
        inner.inset(unit * 0.9f, unit * 0.9f)
        rule.strokeWidth = unit * 0.16f
        rule.alpha = 210
        canvas.drawRect(inner, rule)
        rule.alpha = 255

        val petal = unit * 0.62f
        for (cx in floatArrayOf(inner.left + petal, inner.right - petal)) {
            for (cy in floatArrayOf(inner.top + petal, inner.bottom - petal)) {
                drawRosette(canvas, cx, cy, petal, gold)
            }
        }

        drawDiamond(canvas, r.centerX(), r.top, unit * 0.5f, gold)
        drawDiamond(canvas, r.centerX(), r.bottom, unit * 0.5f, gold)
        drawDiamond(canvas, r.left, r.centerY(), unit * 0.5f, gold)
        drawDiamond(canvas, r.right, r.centerY(), unit * 0.5f, gold)
    }

    private fun drawRosette(canvas: Canvas, cx: Float, cy: Float, radius: Float, gold: Int) {
        fill.color = gold
        canvas.drawCircle(cx, cy, radius * 0.34f, fill)
        rule.color = gold
        rule.strokeWidth = radius * 0.20f
        for (i in 0 until 8) {
            val a = Math.toRadians(i * 45.0)
            val px = cx + (Math.cos(a) * radius * 0.62f).toFloat()
            val py = cy + (Math.sin(a) * radius * 0.62f).toFloat()
            canvas.drawCircle(px, py, radius * 0.30f, rule)
        }
    }

    private fun drawDiamond(canvas: Canvas, cx: Float, cy: Float, half: Float, gold: Int) {
        val path = android.graphics.Path()
        path.moveTo(cx, cy - half)
        path.lineTo(cx + half, cy)
        path.lineTo(cx, cy + half)
        path.lineTo(cx - half, cy)
        path.close()
        fill.color = gold
        canvas.drawPath(path, fill)
    }

    override fun onTouchEvent(event: MotionEvent): Boolean {
        scaleDetector.onTouchEvent(event)
        gestures.onTouchEvent(event)
        if (event.actionMasked == MotionEvent.ACTION_DOWN) {
            parent?.requestDisallowInterceptTouchEvent(zoom > 1.02f)
        }
        return true
    }

    override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) {
        super.onSizeChanged(w, h, oldw, oldh)
        layoutImage()
    }
}
