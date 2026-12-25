package com.gprayer.app.ui.views

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.RectF
import android.view.GestureDetector
import android.view.MotionEvent
import android.view.View
import com.gprayer.app.core.MushafImages
import com.gprayer.app.core.MushafRects
import com.gprayer.app.core.Palette
import java.io.File

/**
 * The printed page, drawn from its image.
 *
 * SPEC (محمد): «الصورة الأصلية تتحط بعرض الشاشة الكامل من غير أي تصغير ومن غير أي هامش جانبي…
 * طول الصفحة أطول من الشاشة، فالقارئ يعرضها كاملة مع تحريك رأسي بسيط» و«تعبئة شفافة من غير أي
 * حدود أو إطار». So the page is drawn edge to edge at the screen's width, its own 2:1 height is
 * kept, and the highlight is a translucent fill laid over the verse's own rectangles.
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

    /** Night reading: the source's own dark file, never a filter over the light one. */
    var night: Boolean = false
        set(value) {
            if (field != value) {
                field = value
                load()
            }
        }

    /** The verse to light up, as "surah:ayah"; null lights nothing. */
    /**
     * الآية المتظللة. المتغيّر ده كان بيتكتب من غير `invalidate()`، فالتظليل ما كانش
     * بيترسم غير لما حاجة تانية تعيد الرسم — يعني الضغطة تفتح الكارت والظل ما يبانش.
     */
    var highlight: String? = null
        set(value) {
            if (field != value) {
                field = value
                invalidate()
            }
        }
        set(value) {
            field = value
            invalidate()
        }

    /** Called with the verse at a tap, or null when the tap is not on a verse. */
    var onVerseTapped: ((String?) -> Unit)? = null

    private var bitmap: Bitmap? = null
    private val paint = Paint(Paint.FILTER_BITMAP_FLAG or Paint.ANTI_ALIAS_FLAG)
    private val hl = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL }
    private val dest = RectF()

    /** Called with the verse under a double tap — the bookmark gesture of the text reader. */
    var onDoubleTapped: ((String?) -> Unit)? = null

    /** الآية اللي تحت نقطة على الشاشة (بإحداثيات الشاشة نفسها). */
    fun verseAtScreenPoint(screenX: Float, screenY: Float): String? {
        val loc = IntArray(2)
        getLocationOnScreen(loc)
        return verseAt(screenX - loc[0], screenY - loc[1])
    }

    /**
     * نفس المستمع هو اللي بيستقبل اللمسة المفردة والضغطتين — من غير مستمع تاني،
     * عشان اللمسة المفردة متتبلعش (ده اللي كسر شيت الآية والتظليل في 1.0.63).
     */
    private val gestureListener = object : GestureDetector.SimpleOnGestureListener() {
        override fun onSingleTapConfirmed(e: MotionEvent): Boolean {
            val verse = verseAt(e.x, e.y)
            android.util.Log.i("GPrayerReader", "tap at " + e.x + "," + e.y + " page=" + page + " verse=" + verse)
            onVerseTapped?.invoke(verse)
            return true
        }

        // «ضغطتين على الصفحة تضيف علامة زي وضع النصي»
        override fun onDoubleTap(e: MotionEvent): Boolean {
            onDoubleTapped?.invoke(verseAt(e.x, e.y))
            return true
        }
    }

    private val gestures = GestureDetector(context, gestureListener)

    init {
        // الضغطتين محتاجة المستمع ده يتسجل، وهو نفسه اللي بياخد اللمسة المفردة
        gestures.setOnDoubleTapListener(gestureListener)
    }

    private fun load() {
        val f: File? = MushafImages.file(context, page, night)
        bitmap = if (f != null) BitmapFactory.decodeFile(f.absolutePath) else null
        if (bitmap == null) bitmap = bundlePage()
        requestLayout()
        invalidate()
    }

    /** A test or a freshly downloaded page can hand the bitmap in directly. */
    fun setBitmap(b: Bitmap?) {
        bitmap = b
        requestLayout()
        invalidate()
    }

    /** The copy that ships with the app: its own dark file when the night reading is on. */
    fun bundlePage(): Bitmap? {
        // الصفحات المدمجة بقت نفس ملفات الحزمة الأصلية بايت ببايت (webp ١٠٨٠×٢٦١٢)،
        // فالمدمج والمنزّل على نفس الهندسة — والحزمة ملهاش نسخة ليلية، فالوضعين نفس الملف.
        val names = listOf("mushaf/p$page.webp")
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

    /**
     * أول سطر كامل في الصفحة وارتفاع السطر، بالبكسل داخل الصورة —
     * الزحلقة بتتقرّب بيهم لأقرب حد سطر عشان النص ما يتقصّش من فوق.
     */
    fun lineMetrics(): Pair<Float, Float>? {
        if (height == 0) return null
        val verses = MushafRects.verses(context, page)
        if (verses.size < 4) return null
        val sy = height / MushafRects.H
        val tops = verses.mapNotNull { v -> MushafRects.of(context, page, v).minOfOrNull { it.top } }
            .map { it * sy }.distinct().sorted()
        if (tops.size < 4) return null
        val diffs = tops.zipWithNext { a, b -> b - a }.filter { it > 0f }.sorted()
        val pitch = diffs[diffs.size / 2]
        if (pitch <= 0f) return null
        return tops.first() to pitch
    }

    /**
     * Where a verse sits inside this view, in view pixels — the balloon and the scroll need it
     * to put the verse above the card instead of under it.
     */
    fun verseBounds(verse: String?): android.graphics.RectF? {
        val v = verse ?: return null
        if (width == 0 || height == 0) return null
        val rects = MushafRects.of(context, page, v)
        if (rects.isEmpty()) return null
        val sx = width / MushafRects.W
        val sy = height / MushafRects.H
        var left = Float.MAX_VALUE
        var top = Float.MAX_VALUE
        var right = -Float.MAX_VALUE
        var bottom = -Float.MAX_VALUE
        for (r in rects) {
            left = minOf(left, r.left * sx)
            top = minOf(top, r.top * sy)
            right = maxOf(right, r.right * sx)
            bottom = maxOf(bottom, r.bottom * sy)
        }
        return android.graphics.RectF(left, top, right, bottom)
    }

    /** The page's height at this width: the source's own 1080x2160. */
    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
        val w = MeasureSpec.getSize(widthMeasureSpec)
        val b = bitmap
        val h = if (w > 0) {
            if (b != null && b.width > 0) (w.toFloat() * b.height / b.width).toInt()
            else (w * 2f).toInt()
        } else 0
        setMeasuredDimension(w, h)
    }

    private fun layoutImage() {
        val b = bitmap ?: return
        dest.set(0f, 0f, width.toFloat(), height.toFloat())
        if (b.width <= 0) return
    }

    /** A point of the screen, in the page image's own pixels. */
    private fun imagePoint(x: Float, y: Float): Pair<Float, Float>? {
        if (bitmap == null || width == 0) return null
        return Pair(x * MushafRects.W / width, y * MushafRects.H / height)
    }

    private fun verseAt(x: Float, y: Float): String? {
        val (ix, iy) = imagePoint(x, y) ?: return null
        return MushafRects.at(context, page, ix, iy)
    }

    override fun onDraw(canvas: Canvas) {
        val b = bitmap ?: return
        layoutImage()
        canvas.drawBitmap(b, null, dest, paint)
        val verse = highlight ?: return
        val rects = MushafRects.of(context, page, verse)
        if (rects.isEmpty()) {
            android.util.Log.w("GPrayerReader", "no rects for page=" + page + " verse=" + verse)
            return
        }
        val sx = width / MushafRects.W
        val sy = height / MushafRects.H
        // «تعبئة شفافة من غير أي حدود أو إطار»: day #E8B44A at 22%, night #3E7B8C at 32%
        hl.color = if (night) 0x523E7B8C else 0x38E8B44A
        for (r in rects) {
            canvas.drawRect(r.left * sx, r.top * sy, r.right * sx, r.bottom * sy, hl)
        }
    }

    override fun onTouchEvent(event: MotionEvent): Boolean {
        gestures.onTouchEvent(event)
        if (event.actionMasked == MotionEvent.ACTION_DOWN) {
            parent?.requestDisallowInterceptTouchEvent(false)
        }
        return true
    }

    override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) {
        super.onSizeChanged(w, h, oldw, oldh)
        layoutImage()
    }
}
