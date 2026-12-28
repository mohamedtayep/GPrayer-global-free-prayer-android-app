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
    var highlight: String? = null

    companion object {
        // نفس حدود التقريب اللي في الوضع النصي، عشان الإحساس يبقى واحد
        private const val ZOOM_MIN = 1f
        private const val ZOOM_MAX = 4f
    }

    // SPEC (محمد): التقريب بالصباعين في وضع الصور كمان، بنفس إحساس الوضع النصي — الصفحة
    // اللي تحت الصباعين تفضل تحتيهم وهم بيفتحوا ويقفلوا، وترجع لحجمها لما تقفل.
    private var pageZoom = 1f
    private var panX = 0f
    private var panY = 0f
    private var pinchStartDistance = 0f
    private var pinchStartZoom = 1f
    private var pinchFocusX = 0f
    private var pinchFocusY = 0f
    private var panning = false
    private var lastPanX = 0f
    private var lastPanY = 0f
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

    /** نقطة في منتصف مستطيل آية (بإحداثيات الـView نفسها) — للاختبارات. */
    internal fun pointForVerseForTest(verse: String): FloatArray? {
        val rects = MushafRects.of(context, page, verse)
        val r = rects.maxByOrNull { it.width() * it.height() } ?: return null
        val b = bitmap ?: return null
        layoutImage()
        val cx = r.centerX()
        val cy = r.centerY()
        return floatArrayOf(
            dest.left + cx * dest.width(),
            dest.top + cy * dest.height()
        )
    }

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
        // SPEC (محمد): الإيماءات: لمسة واحدة تختار الآية، صباعين تقريب، سحب تقليب.
        // الضغطتان (العلامة) اتشالت — مش في القائمة.
        override fun onDoubleTap(e: MotionEvent): Boolean = false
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
        resetZoom()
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
        if (dest.width() <= 0f) return null
        val sx = dest.width() / MushafRects.W
        val sy = dest.height() / MushafRects.H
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

    /**
     * SPEC (محمد): الصورة تملأ عرض الشاشة والطول يتبع النسبة، من غير قص ومن غير تمديد.
     * قبل كده كانت بتتمد على مقاس الـView كله، فالصفحة كانت بتتشوه.
     */
    private fun layoutImage() {
        val b = bitmap ?: return
        if (b.width <= 0 || width == 0) return
        val w = width.toFloat()
        val h = height.toFloat()
        val dh = b.height * (w / b.width)
        val top = (h - dh) / 2f
        dest.set(0f, top, w, top + dh)
    }

    /** A point of the screen, in the page image's own pixels. */
    private fun imagePoint(x: Float, y: Float): Pair<Float, Float>? {
        if (bitmap == null || width == 0) return null
        val px = (x - panX) / pageZoom
        val py = (y - panY) / pageZoom
        if (dest.width() <= 0f || dest.height() <= 0f) return null
        return Pair(
            (px - dest.left) * MushafRects.W / dest.width(),
            (py - dest.top) * MushafRects.H / dest.height()
        )
    }

    private fun verseAt(x: Float, y: Float): String? {
        val (ix, iy) = imagePoint(x, y) ?: return null
        return MushafRects.at(context, page, ix, iy)
    }

    override fun onDraw(canvas: Canvas) {
        val b = bitmap ?: return
        layoutImage()
        val zoomSave = canvas.save()
        canvas.translate(panX, panY)
        canvas.scale(pageZoom, pageZoom)
        canvas.drawBitmap(b, null, dest, paint)
        val verse = highlight ?: return
        val rects = MushafRects.of(context, page, verse)
        if (rects.isEmpty()) {
            android.util.Log.w("GPrayerReader", "no rects for page=" + page + " verse=" + verse)
            return
        }
        if (dest.width() <= 0f) return
        val sx = dest.width() / MushafRects.W
        val sy = dest.height() / MushafRects.H
        // «تعبئة شفافة من غير أي حدود أو إطار»: day #E8B44A at 22%, night #3E7B8C at 32%
        hl.color = if (night) 0x523E7B8C else 0x38E8B44A
        // SPEC (محمد): التظليل يغطي الآية كلها. الخريطة بترجع لكل سطر مستطيل بحجم الكلمات
        // نفسها، فالتظليل كان بيبان على جزء من السطر. هنا بنجمّع مستطيلات السطر الواحد في
        // شريط واحد، وبنمده على عرض عمود النص المطبوع (`crop` في الخريطة) — نفس شكل الشريط
        // اللي في الوضع النصي، وبكده كل سطر من الآية بيتظلل كامل.
        val bands = ArrayList<FloatArray>(4)
        for (r in rects) {
            if (r.bottom - r.top < 0.002f) continue          // شريحة تالفة، مش سطر
            var merged = false
            for (b in bands) {
                val overlap = Math.min(b[3], r.bottom) - Math.max(b[1], r.top)
                val smaller = Math.min(b[3] - b[1], r.bottom - r.top)
                if (smaller > 0f && overlap > smaller * 0.5f) {
                    b[0] = Math.min(b[0], r.left)
                    b[1] = Math.min(b[1], r.top)
                    b[2] = Math.max(b[2], r.right)
                    b[3] = Math.max(b[3], r.bottom)
                    merged = true
                    break
                }
            }
            if (!merged) bands.add(floatArrayOf(r.left, r.top, r.right, r.bottom))
        }
        // عيب محمد (٢٧ ديسمبر): التحديد كان بيمتد على الآيات اللي جنب الآية، لأن الشريط
        // كان بيتمدد لعرض عمود النص كله. دلوقتي الشريط بيقف عند حدود كلمات الآية نفسها
        // (+ هامش صغير) — مفيش أي كلمة من آية تانية جواه.
        for (band in bands) {
            val pad = 0.004f
            val left = (band[0] - pad).coerceAtLeast(0f)
            val right = (band[2] + pad).coerceAtMost(1f)
            canvas.drawRect(
                dest.left + left * sx, dest.top + band[1] * sy,
                dest.left + right * sx, dest.top + band[3] * sy, hl
            )
        }
        canvas.restoreToCount(zoomSave)
    }

    override fun onTouchEvent(event: MotionEvent): Boolean {
        when (event.actionMasked) {
            MotionEvent.ACTION_POINTER_DOWN -> startPinch(event)
            MotionEvent.ACTION_MOVE -> {
                if (event.pointerCount >= 2) updatePinch(event)
                else if (pageZoom > 1.01f) {
                    if (panning) {
                        panBy(event.x - lastPanX, event.y - lastPanY)
                        lastPanX = event.x
                        lastPanY = event.y
                    }
                }
            }
            MotionEvent.ACTION_DOWN -> {
                panning = pageZoom > 1.01f
                lastPanX = event.x
                lastPanY = event.y
                parent?.requestDisallowInterceptTouchEvent(panning)
            }
            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                endPinch()
                panning = false
                if (pageZoom <= 1.01f) parent?.requestDisallowInterceptTouchEvent(false)
            }
        }
        // a zoomed page pans; at its own size the page keeps its taps and its pager
        if (pageZoom <= 1.01f || event.pointerCount >= 2) gestures.onTouchEvent(event)
        return true
    }

    private fun startPinch(event: MotionEvent) {
        pinchStartDistance = distanceBetween(event).coerceAtLeast(1f)
        pinchStartZoom = pageZoom
        pinchFocusX = (event.getX(0) + event.getX(1)) / 2f
        pinchFocusY = (event.getY(0) + event.getY(1)) / 2f
        parent?.requestDisallowInterceptTouchEvent(true)
    }

    private fun updatePinch(event: MotionEvent) {
        if (pinchStartDistance <= 0f) return
        val factor = distanceBetween(event) / pinchStartDistance
        val next = (pinchStartZoom * factor).coerceIn(ZOOM_MIN, ZOOM_MAX)
        val focusX = (event.getX(0) + event.getX(1)) / 2f
        val focusY = (event.getY(0) + event.getY(1)) / 2f
        val pageX = (pinchFocusX - panX) / pageZoom
        val pageY = (pinchFocusY - panY) / pageZoom
        pageZoom = next
        panX = focusX - pageX * pageZoom
        panY = focusY - pageY * pageZoom
        clampPan()
        if (pageZoom <= 1.01f) resetZoom()
        invalidate()
    }

    private fun endPinch() {
        pinchStartDistance = 0f
    }

    private fun distanceBetween(event: MotionEvent): Float {
        if (event.pointerCount < 2) return 0f
        val dx = event.getX(1) - event.getX(0)
        val dy = event.getY(1) - event.getY(0)
        return kotlin.math.hypot(dx, dy)
    }

    private fun panBy(dx: Float, dy: Float) {
        panX += dx
        panY += dy
        clampPan()
        invalidate()
    }

    private fun clampPan() {
        val maxX = (width * (pageZoom - 1f)).coerceAtLeast(0f)
        val maxY = (height * (pageZoom - 1f)).coerceAtLeast(0f)
        panX = panX.coerceIn(-maxX, 0f)
        panY = panY.coerceIn(-maxY, 0f)
    }

    private fun resetZoom() {
        pageZoom = 1f
        panX = 0f
        panY = 0f
        pinchStartDistance = 0f
        invalidate()
    }

    internal fun zoomForTest(): Float = pageZoom

    override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) {
        super.onSizeChanged(w, h, oldw, oldh)
        layoutImage()
    }
}
