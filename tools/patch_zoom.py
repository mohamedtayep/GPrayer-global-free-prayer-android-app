p='app/src/main/java/com/gprayer/app/ui/views/WrittenPageView.kt'
s=open(p).read()

# ---------------------------------------------------------------- zoom state
anchor = """    /** Fires a single tap once the window for a second tap has closed. */"""
zoom_fields = """    // ------------------------------------------------------------------ the page's own zoom
    // SPEC: the page behaves like a printed sheet: two fingers pinch it between 1x and 4x, one
    // finger pans it while it is enlarged, and it comes back to 1x with the small chip.
    private var pageZoom = 1f
    private var panX = 0f
    private var panY = 0f
    private var pinchStartDistance = 0f
    private var pinchStartZoom = 1f
    private var pinchFocusX = 0f
    private var pinchFocusY = 0f
    private var panStartX = 0f
    private var panStartY = 0f
    private var zoomChip: android.widget.TextView? = null

    /** Fires a single tap once the window for a second tap has closed. */"""
assert anchor in s
s = s.replace(anchor, zoom_fields, 1)

# ---------------------------------------------------------------- pinch handling
old_touch = """    override fun dispatchTouchEvent(event: android.view.MotionEvent): Boolean {
        handlePress(event)"""
new_touch = """    override fun dispatchTouchEvent(event: android.view.MotionEvent): Boolean {
        if (event.pointerCount >= 2) {
            when (event.actionMasked) {
                android.view.MotionEvent.ACTION_POINTER_DOWN -> startPinch(event)
                android.view.MotionEvent.ACTION_MOVE -> updatePinch(event)
                android.view.MotionEvent.ACTION_POINTER_UP,
                android.view.MotionEvent.ACTION_UP,
                android.view.MotionEvent.ACTION_CANCEL -> {
                    if (event.pointerCount <= 2) endPinch()
                }
            }
            // while the page is enlarged the pager must not steal the gesture for a page turn
            parent?.requestDisallowInterceptTouchEvent(true)
        }
        if (pageZoom > 1.01f && !holdFired && event.actionMasked == android.view.MotionEvent.ACTION_MOVE) {
            // one finger on an enlarged page moves the page, it does not turn it
            panBy(event.x - downX, event.y - downY)
            downX = event.x
            downY = event.y
        }
        handlePress(event)"""
assert old_touch in s
s = s.replace(old_touch, new_touch, 1)

# ---------------------------------------------------------------- zoom helpers, before dispatchDraw
old_draw = """    /** SPEC: 2x, a rounded window over the page, above the finger so the word stays readable. */
    override fun dispatchDraw(canvas: Canvas) {
        // The washes go down under the letters but over the page's own background, which the
        // view paints before its children: this is the one place both are true.
        paintWashes(canvas)
        super.dispatchDraw(canvas)"""
new_draw = """    // ------------------------------------------------------------------ pinch, pan, reset

    private fun startPinch(event: android.view.MotionEvent) {
        pinchStartDistance = distanceBetween(event).coerceAtLeast(1f)
        pinchStartZoom = pageZoom
        val mid = midpoint(event)
        pinchFocusX = mid.first
        pinchFocusY = mid.second
    }

    private fun updatePinch(event: android.view.MotionEvent) {
        if (pinchStartDistance <= 0f) return
        val factor = distanceBetween(event) / pinchStartDistance
        val next = (pinchStartZoom * factor).coerceIn(ZOOM_MIN, ZOOM_MAX)
        // the paper under the two fingers stays under them while they open and close
        val pageX = (pinchFocusX - panX) / pageZoom
        val pageY = (pinchFocusY - panY) / pageZoom
        pageZoom = next
        panX = pinchFocusX - pageX * pageZoom
        panY = pinchFocusY - pageY * pageZoom
        clampPan()
        if (pageZoom <= 1.01f) {
            pageZoom = 1f
            panX = 0f
            panY = 0f
        }
        showZoomChip(pageZoom > 1.01f)
        invalidate()
    }

    private fun endPinch() {
        pinchStartDistance = 0f
        // the page came back to its own size: the pager takes the finger again
        if (pageZoom <= 1.01f) parent?.requestDisallowInterceptTouchEvent(false)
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

    /** Back to the page's own size, from the chip or from anywhere else. */
    fun resetZoom() {
        pageZoom = 1f
        panX = 0f
        panY = 0f
        showZoomChip(false)
        parent?.requestDisallowInterceptTouchEvent(false)
        invalidate()
    }

    private fun distanceBetween(event: android.view.MotionEvent): Float {
        if (event.pointerCount < 2) return 0f
        val dx = event.getX(1) - event.getX(0)
        val dy = event.getY(1) - event.getY(0)
        return kotlin.math.hypot(dx, dy)
    }

    private fun midpoint(event: android.view.MotionEvent): Pair<Float, Float> =
        if (event.pointerCount < 2) event.x to event.y
        else ((event.getX(0) + event.getX(1)) / 2f) to ((event.getY(0) + event.getY(1)) / 2f)

    /** The small gold chip that says the page is enlarged and puts it back. */
    private fun showZoomChip(visible: Boolean) {
        val chip = zoomChip ?: android.widget.TextView(context).apply {
            text = "\\u0661\\u00D7"
            textSize = 13f
            setTextColor(0xFFE0BC77.toInt())
            gravity = Gravity.CENTER
            setPadding(dp(10f), dp(6f), dp(10f), dp(6f))
            background = GradientDrawable().apply {
                cornerRadius = dp(16f).toFloat()
                setColor(0xCC0C242C.toInt())
                setStroke(dp(1f), 0x66E0BC77)
            }
            setOnClickListener { resetZoom() }
            contentDescription = "إرجاع التكبير"
        }.also {
            zoomChip = it
            addView(it, LayoutParams(dp(52f), dp(32f), Gravity.TOP or Gravity.END).apply {
                topMargin = dp(10f)
                marginEnd = dp(12f)
            })
        }
        chip.visibility = if (visible) View.VISIBLE else View.GONE
    }

    /** The page's zoom and the pan that follows it, for the tests that prove the gesture. */
    internal fun pageZoomForTest(): Float = pageZoom
    internal fun panForTest(): Pair<Float, Float> = panX to panY

    /** SPEC: 2x, a rounded window over the page, above the finger so the word stays readable. */
    override fun dispatchDraw(canvas: Canvas) {
        val zoomSave = canvas.save()
        canvas.translate(panX, panY)
        canvas.scale(pageZoom, pageZoom)
        // The washes go down under the letters but over the page's own background, which the
        // view paints before its children: this is the one place both are true.
        paintWashes(canvas)
        super.dispatchDraw(canvas)
        canvas.restoreToCount(zoomSave)"""
assert old_draw in s
s = s.replace(old_draw, new_draw, 1)

# ---------------------------------------------------------------- constants
s = s.replace("""        const val DOUBLE_TAP_MS = 220L""",
"""        const val DOUBLE_TAP_MS = 220L

        /** The page's own pinch range: its printed size up to four times that. */
        const val ZOOM_MIN = 1f
        const val ZOOM_MAX = 4f""")

open(p,'w').write(s)
print('zoom written')
