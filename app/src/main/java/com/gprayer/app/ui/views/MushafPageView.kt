package com.gprayer.app.ui.views

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.util.AttributeSet
import android.view.MotionEvent
import android.widget.FrameLayout
import android.widget.ImageView
import com.gprayer.app.core.MushafPages
import java.io.File

/**
 * One page of the printed Madinah mushaf, exactly as published: the sheet carries its own
 * frame, its surah band and its page number. The only thing this view adds is handling -
 * a tap asks for the controls, a double tap or a pinch zooms, a drag belongs to the pager.
 */
class MushafPageView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null
) : FrameLayout(context, attrs) {

    private val image = ImageView(context).apply {
        scaleType = ImageView.ScaleType.FIT_CENTER
        layoutParams = LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT)
    }

    private val io = java.util.concurrent.Executors.newSingleThreadExecutor()
    private val main = android.os.Handler(android.os.Looper.getMainLooper())
    private var page = 0
    private var zoom = 1f

    var onPageTap: (() -> Unit)? = null

    /** A double tap marks the page; zooming is the two-finger gesture. */
    var onPageDoubleTap: (() -> Unit)? = null
    var onAyahClick: ((surah: Int, ayah: Int) -> Unit)? = null
    var onZoomChanged: ((Boolean) -> Unit)? = null

    private companion object {
        val cache = object : android.util.LruCache<String, Bitmap>(
            (Runtime.getRuntime().maxMemory() / 8).toInt()
        ) {
            override fun sizeOf(key: String, value: Bitmap): Int = value.byteCount
        }
    }

    init {
        addView(image)
    }

    fun setPage(context: Context, page: Int, dark: Boolean) {
        this.page = page
        image.colorFilter = if (dark) nightFilter() else dayFilter()
        val file: File = MushafPages.pageFile(context, page)
        val key = "page_$page"
        cache.get(key)?.let {
            image.setImageBitmap(it)
            return
        }
        image.setImageBitmap(null)
        val target = if (width > 0) width else resources.displayMetrics.widthPixels
        io.execute {
            val bitmap = decode(file, target)
            main.post {
                if (this.page == page && bitmap != null) image.setImageBitmap(bitmap)
            }
        }
    }

    /** Decode at the width the screen shows, so memory stays honest on a 604-page set. */
    private fun decode(file: File, targetWidth: Int): Bitmap? {
        if (!file.exists()) return null
        return try {
            val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            BitmapFactory.decodeFile(file.path, bounds)
            var sample = 1
            while (bounds.outWidth / (sample * 2) >= targetWidth) sample *= 2
            val options = BitmapFactory.Options().apply {
                inSampleSize = sample
                inPreferredConfig = Bitmap.Config.RGB_565
            }
            val bitmap = BitmapFactory.decodeFile(file.path, options)
            if (bitmap != null) cache.put("page_$page", bitmap)
            bitmap
        } catch (e: Exception) {
            null
        }
    }

    /** The sheet is printed on white paper; the app reads on cream, and at night on dark. */
    private fun dayFilter(): android.graphics.ColorMatrixColorFilter =
        tint(floatArrayOf(42f, 38f, 34f), floatArrayOf(247f, 241f, 228f))

    private fun nightFilter(): android.graphics.ColorMatrixColorFilter =
        tint(floatArrayOf(232f, 223f, 204f), floatArrayOf(20f, 17f, 14f))

    private fun tint(ink: FloatArray, paper: FloatArray): android.graphics.ColorMatrixColorFilter {
        val m = FloatArray(20)
        for (channel in 0..2) {
            val scale = (ink[channel] - paper[channel]) / (35f - 255f)
            val offset = paper[channel] - scale * 255f
            m[channel * 5 + channel] = scale
            m[channel * 5 + 4] = offset
        }
        m[15] = 0f; m[16] = 0f; m[17] = 0f; m[18] = 1f; m[19] = 0f
        return android.graphics.ColorMatrixColorFilter(android.graphics.ColorMatrix(m))
    }

    private val scaleDetector = android.view.ScaleGestureDetector(
        context,
        object : android.view.ScaleGestureDetector.SimpleOnScaleGestureListener() {
            override fun onScale(detector: android.view.ScaleGestureDetector): Boolean {
                applyZoom((zoom * detector.scaleFactor).coerceIn(1f, 4f), detector.focusX, detector.focusY)
                return true
            }

            override fun onScaleEnd(detector: android.view.ScaleGestureDetector) {
                if (zoom < 1.05f) resetZoom()
            }
        })

    private fun applyZoom(next: Float, focusX: Float, focusY: Float) {
        val previous = zoom
        if (kotlin.math.abs(next - previous) < 0.001f) return
        val factor = next / previous
        translationX = focusX - factor * (focusX - translationX)
        translationY = focusY - factor * (focusY - translationY)
        zoom = next
        scaleX = next
        scaleY = next
        clampTranslation()
        onZoomChanged?.invoke(next > 1.01f)
    }

    fun resetZoom() {
        zoom = 1f
        scaleX = 1f
        scaleY = 1f
        translationX = 0f
        translationY = 0f
        onZoomChanged?.invoke(false)
    }

    private fun clampTranslation() {
        val maxX = width * (zoom - 1f)
        val maxY = height * (zoom - 1f)
        translationX = translationX.coerceIn(-maxX, 0f)
        translationY = translationY.coerceIn(-maxY, 0f)
    }

    private val gestures = android.view.GestureDetector(context,
        object : android.view.GestureDetector.SimpleOnGestureListener() {
            override fun onSingleTapConfirmed(e: MotionEvent): Boolean {
                onPageTap?.invoke()
                return true
            }

            override fun onDoubleTap(e: MotionEvent): Boolean {
                onPageDoubleTap?.invoke()
                return true
            }
        })

    private var lastTouchX = 0f
    private var lastTouchY = 0f

    override fun onTouchEvent(event: MotionEvent): Boolean {
        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                lastTouchX = event.x
                lastTouchY = event.y
            }
            MotionEvent.ACTION_MOVE -> {
                if (zoom > 1.01f && !scaleDetector.isInProgress) {
                    translationX += event.x - lastTouchX
                    translationY += event.y - lastTouchY
                    clampTranslation()
                }
                lastTouchX = event.x
                lastTouchY = event.y
            }
        }
        scaleDetector.onTouchEvent(event)
        gestures.onTouchEvent(event)
        // At rest the page never consumes a drag: the pager owns it.
        return zoom > 1.01f
    }
}
