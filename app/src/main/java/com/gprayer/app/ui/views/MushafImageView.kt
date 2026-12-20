package com.gprayer.app.ui.views

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.ColorMatrix
import android.graphics.ColorMatrixColorFilter
import android.graphics.Paint
import android.graphics.Rect
import android.graphics.RectF
import android.os.Handler
import android.os.Looper
import android.util.LruCache
import android.view.GestureDetector
import android.view.MotionEvent
import android.view.View
import com.gprayer.app.core.Digits
import java.io.File
import java.util.concurrent.Executors

/**
 * One printed page of the mushaf, drawn as it was printed: the page image, fitted to the screen
 * with its own margins, never stretched and never redrawn as text.
 *
 * The gestures are the reader's: a tap hides the chrome, a double tap marks the page, a long
 * press shares it as an image. The page cannot answer a tap on a single verse - the trade-off
 * accepted when the mushaf became the printed pages instead of a text layout.
 */
class MushafImageView(context: Context) : View(context) {

    var onTap: (() -> Unit)? = null
    var onDoubleTap: (() -> Unit)? = null
    var onLongPress: (() -> Unit)? = null

    /** The printed page's number, drawn in its own medallion under the page. */
    var pageNumber: Int = 0
    var medallionColor: Int = 0xFFB08A3E.toInt()

    /** The printed header band: the juz on the right, the surah on the left. */
    var headerRight: String = ""
    var headerLeft: String = ""

    /** Night mode: the printed sheet is turned into dark paper with light ink. */
    var night: Boolean = false
        set(value) {
            field = value
            paint.colorFilter = if (value) ColorMatrixColorFilter(NIGHT_MATRIX) else null
            invalidate()
        }

    private var page: Bitmap? = null

    /** The file this view is waiting for; a late decode for an older page is dropped. */
    private var wantedKey: String? = null
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
    private val source = Rect()
    private val target = RectF()
    private companion object {
        /** Four pages of screen-sized bitmaps: the page in hand and its neighbours. */
        val CACHE = object : LruCache<String, Bitmap>(4) {
            override fun sizeOf(key: String, value: Bitmap): Int = 1
        }
        val LOADER = Executors.newSingleThreadExecutor { r -> Thread(r, "mushaf-page").apply { isDaemon = true } }
        val MAIN = Handler(Looper.getMainLooper())

        /**
         * White paper to near black, black ink to warm cream: out = -0.75 * in + 201.
         * A plain inversion would leave the page glaring; the scale keeps the night page dim.
         */
        val NIGHT_MATRIX = ColorMatrix(
            floatArrayOf(
                -0.75f, 0f, 0f, 0f, 201f,
                0f, -0.75f, 0f, 0f, 197f,
                0f, 0f, -0.75f, 0f, 193f,
                0f, 0f, 0f, 1f, 0f
            )
        )
    }

    private val paperPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL }

    private val headerPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        textSize = 15f * context.resources.displayMetrics.density
        typeface = android.graphics.Typeface.DEFAULT_BOLD
    }
    private val rulePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE }

    private val medallionPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = 2.2f * context.resources.displayMetrics.density
    }
    private val numberPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        textAlign = Paint.Align.CENTER
    }

    private val gestures = GestureDetector(context, object : GestureDetector.SimpleOnGestureListener() {
        override fun onDown(e: MotionEvent): Boolean = true
        override fun onSingleTapUp(e: MotionEvent): Boolean {
            onTap?.invoke()
            return true
        }
        override fun onDoubleTap(e: MotionEvent): Boolean {
            onDoubleTap?.invoke()
            return true
        }
        override fun onLongPress(e: MotionEvent) {
            onLongPress?.invoke()
        }
    })

    init {
        isClickable = true
        setLayerType(LAYER_TYPE_HARDWARE, null)
    }

    /** Shows the page file; a file that cannot be decoded leaves the view blank rather than throwing. */
    fun show(file: File) {
        val key = file.absolutePath
        wantedKey = key
        CACHE.get(key)?.let {
            page = it
            invalidate()
            return
        }
        // A full page is 1240x2480: decoded whole it is ~12 MB, and the pager holds several.
        // The page is only ever drawn at screen size, so it is decoded at screen size.
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeFile(file.absolutePath, bounds)
        var sample = 1
        val target = (resources.displayMetrics.widthPixels.coerceAtLeast(720) * 1.6f).toInt()
        while (bounds.outWidth / (sample * 2) >= target) sample *= 2
        val options = BitmapFactory.Options().apply { inSampleSize = sample }
        // SPEC: the decode runs off the main thread and the result is kept in a small cache,
        // so turning pages never blocks the finger and the same page is never decoded twice.
        LOADER.execute {
            val decoded = try {
                BitmapFactory.decodeFile(file.absolutePath, options)
            } catch (e: Exception) {
                null
            } catch (o: OutOfMemoryError) {
                null
            }
            if (decoded != null) CACHE.put(key, decoded)
            MAIN.post {
                if (wantedKey == key) {
                    page = decoded
                    invalidate()
                }
            }
        }
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        val bitmap = page ?: return
        // SPEC: the page is fitted inside the padding, not behind it - the recitation bar
        // floats over the bottom of the screen and must never sit on the last line of a page.
        val boxLeft = paddingLeft.toFloat()
        val boxTop = paddingTop.toFloat()
        val boxRight = (width - paddingRight).toFloat()
        val boxBottom = (height - paddingBottom).toFloat()
        if (boxRight <= boxLeft || boxBottom <= boxTop) return
        // SPEC: the page's number sits in a medallion of its own under the page, so it is on
        // screen for every page - the printed sheets carry no page number in the image.
        val density = resources.displayMetrics.density
        val strip = if (pageNumber > 0 && boxBottom - boxTop > 160f * density) 30f * density else 0f
        val band = if ((headerRight.isNotBlank() || headerLeft.isNotBlank()) && boxBottom - boxTop > 220f * density) {
            30f * density
        } else {
            0f
        }
        val pageTop = boxTop + band
        val pageBottom = boxBottom - strip
        source.set(0, 0, bitmap.width, bitmap.height)
        val scale = minOf((boxRight - boxLeft) / bitmap.width, (pageBottom - pageTop) / bitmap.height)
        val drawnWidth = bitmap.width * scale
        val drawnHeight = bitmap.height * scale
        val left = boxLeft + (boxRight - boxLeft - drawnWidth) / 2f
        val top = pageTop + (pageBottom - pageTop - drawnHeight) / 2f
        target.set(left, top, left + drawnWidth, top + drawnHeight)
        canvas.drawBitmap(bitmap, source, target, paint)
        if (band > 0f) drawHeader(canvas, left, left + drawnWidth, boxTop, band)
        if (strip > 0f) {
            // SPEC: the page number sits in the page's own bottom margin, centred, as printed -
            // a band of the same paper under the sheet carries the medallion.
            paperPaint.color = if (night) 0xFF14110E.toInt() else 0xFFF7F1E4.toInt()
            canvas.drawRect(left, pageBottom, left + drawnWidth, boxBottom, paperPaint)
            drawMedallion(canvas, (left + left + drawnWidth) / 2f, pageBottom + strip / 2f, strip)
        }
    }

    /**
     * SPEC: the page's own header - the juz on the right, the surah on the left, over a band of
     * the page's paper with a rule under it, the way a printed mushaf carries them.
     */
    private fun drawHeader(canvas: Canvas, left: Float, right: Float, top: Float, band: Float) {
        val density = resources.displayMetrics.density
        val paper = if (night) 0xFF14110E.toInt() else 0xFFF7F1E4.toInt()
        val ink = if (night) 0xFFEDE4D2.toInt() else 0xFF2A2118.toInt()
        paperPaint.color = paper
        canvas.drawRect(left, top, right, top + band, paperPaint)
        rulePaint.color = ink
        rulePaint.strokeWidth = 1.2f * density
        canvas.drawLine(left + 8f * density, top + band - 2f * density, right - 8f * density, top + band - 2f * density, rulePaint)
        headerPaint.color = ink
        headerPaint.textSize = 14f * density
        val baseline = top + band / 2f - (headerPaint.descent() + headerPaint.ascent()) / 2f
        headerPaint.textAlign = Paint.Align.RIGHT
        if (headerRight.isNotBlank()) canvas.drawText(headerRight, right - 10f * density, baseline, headerPaint)
        headerPaint.textAlign = Paint.Align.LEFT
        if (headerLeft.isNotBlank()) canvas.drawText(headerLeft, left + 10f * density, baseline, headerPaint)
    }

    /** A ring in the page's ink with the page number inside it. */
    private fun drawMedallion(canvas: Canvas, cx: Float, cy: Float, strip: Float) {
        val density = resources.displayMetrics.density
        val radius = minOf(strip / 2f - 2f * density, 15f * density)
        if (radius <= 0f) return
        medallionPaint.color = medallionColor
        numberPaint.color = medallionColor
        numberPaint.textSize = radius * 1.25f
        canvas.drawCircle(cx, cy, radius, medallionPaint)
        val baseline = cy - (numberPaint.descent() + numberPaint.ascent()) / 2f
        canvas.drawText(Digits.of(pageNumber), cx, baseline, numberPaint)
    }

    override fun onTouchEvent(event: MotionEvent): Boolean {
        gestures.onTouchEvent(event)
        return true
    }

    override fun onDetachedFromWindow() {
        super.onDetachedFromWindow()
        page = null
    }
}
