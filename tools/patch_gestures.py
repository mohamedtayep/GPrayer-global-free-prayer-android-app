import re
p='app/src/main/java/com/gprayer/app/ui/views/WrittenPageView.kt'
s=open(p).read()

anchor_field = """    /** The loupe: a magnified window on the page that follows the finger while it is held. */"""
new_fields = """    // ------------------------------------------------------------------ the four gestures
    // SPEC: one page, four gestures, no overlap. A tap opens the verse, a hold selects a word,
    // two taps mark the verse, and two fingers pinch the page. Each one cancels the others.
    private val tapHandler = android.os.Handler(android.os.Looper.getMainLooper())
    private var tapX = 0f
    private var tapY = 0f
    private var lastTapUp = 0L
    private var holdFired = false
    private var twoFingers = false
    private var movedFar = false

    /** Fires a single tap once the window for a second tap has closed. */
    private val tapRun = Runnable {
        val span = verseAt(tapX, tapY)
        if (span != null) onAyahClick?.invoke(span.surah, span.ayah) else onPageTap?.invoke()
    }

    /** The loupe: a magnified window on the page that follows the finger while it is held. */"""
assert anchor_field in s
s = s.replace(anchor_field, new_fields, 1)

old_hold = """        holdRun = Runnable {
            debugHolds++
            if (Prefs.loupe) {
                startLoupe(downX, downY)
                return@Runnable
            }"""
new_hold = """        holdRun = Runnable {
            debugHolds++
            // SPEC: two fingers on the page are never a hold: they are the pinch, and nothing else.
            if (twoFingers) return@Runnable
            holdFired = true
            // the hold answers the tap: a tap that follows it must not open the verse as well
            tapHandler.removeCallbacks(tapRun)
            lastTapUp = 0L"""
assert old_hold in s
s = s.replace(old_hold, new_hold, 1)

old_verse = """                if (verse != null) {
                    anchor = verse.surah to verse.ayah
                    onAyahLongPress?.invoke(verse.surah, verse.ayah)
                }
            }
        }"""
new_verse = """                if (verse != null) {
                    anchor = verse.surah to verse.ayah
                    onAyahLongPress?.invoke(verse.surah, verse.ayah)
                } else {
                    // empty paper: the hold keeps its old meaning there, sharing the page itself
                    onPageLongPress?.invoke()
                }
            }
        }"""
assert old_verse in s
s = s.replace(old_verse, new_verse, 1)

old_down = """                    holdFired = false
                    movedFar = false"""
new_down = """                    holdFired = false
                    movedFar = false"""
# DOWN block
old_press = """                android.view.MotionEvent.ACTION_DOWN -> {
                    onPageTouchDown?.invoke()
                    downX = event.x
                    downY = event.y
                    // SPEC: the hold is timed here, not left to the text view's own long click:
                    // the page reads the press itself, so the loupe and the word selection always
                    // get it first, whatever else sits on the page.
                    hold.removeCallbacks(holdRun)
                    hold.postDelayed(holdRun, HOLD_MS)
                }"""
new_press = """                android.view.MotionEvent.ACTION_DOWN -> {
                    onPageTouchDown?.invoke()
                    downX = event.x
                    downY = event.y
                    holdFired = false
                    movedFar = false
                    twoFingers = event.pointerCount > 1
                    // a new press decides for itself: the tap waiting on the last one is dropped
                    tapHandler.removeCallbacks(tapRun)
                    hold.removeCallbacks(holdRun)
                    // SPEC: the hold is timed here, not left to the text view's own long click:
                    // the page reads the press itself, so word selection always gets it first.
                    if (!twoFingers) hold.postDelayed(holdRun, HOLD_MS)
                }
                android.view.MotionEvent.ACTION_POINTER_DOWN -> {
                    // the second finger turns the gesture into a pinch: no tap, no hold, no pick
                    twoFingers = true
                    hold.removeCallbacks(holdRun)
                    tapHandler.removeCallbacks(tapRun)
                    lastTapUp = 0L
                    anchor = null
                    clearWordSelection()
                    stopLoupe()
                }"""
assert old_press in s
s = s.replace(old_press, new_press, 1)

old_move = """                android.view.MotionEvent.ACTION_MOVE -> {
                    if (!loupeOn && anchor == null &&
                        (kotlin.math.abs(event.x - downX) > dp(10f) || kotlin.math.abs(event.y - downY) > dp(10f))
                    ) {
                        hold.removeCallbacks(holdRun)
                    }"""
new_move = """                android.view.MotionEvent.ACTION_MOVE -> {
                    // a pinch in progress reads no words and starts no hold
                    if (twoFingers) return
                    if (!loupeOn && anchor == null &&
                        (kotlin.math.abs(event.x - downX) > dp(10f) || kotlin.math.abs(event.y - downY) > dp(10f))
                    ) {
                        movedFar = true
                        hold.removeCallbacks(holdRun)
                    }"""
assert old_move in s
s = s.replace(old_move, new_move, 1)

old_up = """                android.view.MotionEvent.ACTION_UP,
                android.view.MotionEvent.ACTION_CANCEL -> {
                    hold.removeCallbacks(holdRun)
                    anchor = null
                    stopLoupe()
                }
            }
    }"""
new_up = """                android.view.MotionEvent.ACTION_UP -> {
                    hold.removeCallbacks(holdRun)
                    anchor = null
                    stopLoupe()
                    val wasTwoFingers = twoFingers
                    if (event.pointerCount <= 1) twoFingers = false
                    // a pinch, a hold and a drag are not taps
                    if (wasTwoFingers || holdFired || movedFar) return
                    decideTap()
                }
                android.view.MotionEvent.ACTION_CANCEL -> {
                    hold.removeCallbacks(holdRun)
                    tapHandler.removeCallbacks(tapRun)
                    anchor = null
                    twoFingers = false
                    stopLoupe()
                }
            }
    }

    /**
     * SPEC: a tap is decided only after the window for a second tap has closed, so a double tap
     * is never read as two taps - and the wait is the shortest one that still tells them apart.
     */
    private fun decideTap() {
        val now = android.os.SystemClock.uptimeMillis()
        if (lastTapUp != 0L && now - lastTapUp <= DOUBLE_TAP_MS) {
            // the second tap of a double tap: the first one never becomes a tap of its own
            lastTapUp = 0L
            tapHandler.removeCallbacks(tapRun)
            onPageDoubleTap?.invoke()
            return
        }
        lastTapUp = now
        tapX = downX
        tapY = downY
        tapHandler.removeCallbacks(tapRun)
        tapHandler.postDelayed(tapRun, DOUBLE_TAP_MS)
    }"""
assert old_up in s
s = s.replace(old_up, new_up, 1)

old_detector = """    private val gestures = GestureDetector(context, object : GestureDetector.SimpleOnGestureListener() {
        override fun onSingleTapConfirmed(e: MotionEvent): Boolean {
            val span = verseAt(e.x, e.y)
            if (span != null) onAyahClick?.invoke(span.surah, span.ayah) else onPageTap?.invoke()
            return true
        }

        override fun onDoubleTap(e: MotionEvent): Boolean {
            onPageDoubleTap?.invoke()
            return true
        }

        override fun onLongPress(e: MotionEvent) {
            onPageLongPress?.invoke()
        }
    })

"""
assert old_detector in s
s = s.replace(old_detector, "", 1)

old_touch = """    override fun onTouchEvent(event: MotionEvent): Boolean {
        gestures.onTouchEvent(event)
        // A view that answers false on DOWN never sees the UP: the detector then never fires
        // and the page reads as dead to the finger. Consume the stream here; a real drag still
        // reaches the pager or the list, because they intercept on MOVE and send us a CANCEL.
        return true
    }"""
new_touch = """    override fun onTouchEvent(event: MotionEvent): Boolean {
        // The page reads the whole stream itself: the four gestures are decided in handlePress.
        // A real drag still reaches the pager or the list, because they intercept on MOVE and
        // send this view a CANCEL.
        return true
    }"""
assert old_touch in s
s = s.replace(old_touch, new_touch, 1)

s = s.replace("""        /** How long a press must last before it counts as a hold. */
        const val HOLD_MS = 420L""",
"""        /** How long a press must last before it counts as a hold. */
        const val HOLD_MS = 420L

        /**
         * How long the page waits before it calls a press a tap: long enough to tell a double
         * tap from two taps, short enough that a tap still feels immediate.
         */
        const val DOUBLE_TAP_MS = 220L""")
open(p,'w').write(s)
print('gesture machine written')
