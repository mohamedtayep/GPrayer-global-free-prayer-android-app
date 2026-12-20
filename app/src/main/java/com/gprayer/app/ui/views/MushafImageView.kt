package com.gprayer.app.ui.views

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Rect
import android.graphics.RectF
import android.view.GestureDetector
import android.view.MotionEvent
import android.view.View
import java.io.File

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

    private var page: Bitmap? = null
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
    private val source = Rect()
    private val target = RectF()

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
        page = try {
            BitmapFactory.decodeFile(file.absolutePath)
        } catch (e: Exception) {
            null
        } catch (o: OutOfMemoryError) {
            null
        }
        invalidate()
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
        source.set(0, 0, bitmap.width, bitmap.height)
        val scale = minOf((boxRight - boxLeft) / bitmap.width, (boxBottom - boxTop) / bitmap.height)
        val drawnWidth = bitmap.width * scale
        val drawnHeight = bitmap.height * scale
        val left = boxLeft + (boxRight - boxLeft - drawnWidth) / 2f
        val top = boxTop + (boxBottom - boxTop - drawnHeight) / 2f
        target.set(left, top, left + drawnWidth, top + drawnHeight)
        canvas.drawBitmap(bitmap, source, target, paint)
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
