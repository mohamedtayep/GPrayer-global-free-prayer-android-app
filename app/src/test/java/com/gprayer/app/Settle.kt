package com.gprayer.app

import android.graphics.Bitmap
import android.graphics.Canvas
import android.view.View

/**
 * Measures, lays out and draws [root], then lays it out once more.
 *
 * The written page fits its text inside `onLayout` (`fit()` sets the page text and asks for a
 * new pass). A real device gets that second pass on the next frame; a Robolectric test that
 * only calls measure/layout does not, and the page's `TextView` keeps `layout == null`, so
 * `verseUnder` finds nothing and every tap test fails for the wrong reason.
 */
internal fun settle(root: View, w: Int, h: Int) {
    val exactlyW = View.MeasureSpec.makeMeasureSpec(w, View.MeasureSpec.EXACTLY)
    val exactlyH = View.MeasureSpec.makeMeasureSpec(h, View.MeasureSpec.EXACTLY)
    root.measure(exactlyW, exactlyH)
    root.layout(0, 0, w, h)
    val bitmap = Bitmap.createBitmap(w.coerceAtLeast(1), h.coerceAtLeast(1), Bitmap.Config.ARGB_8888)
    try {
        root.draw(Canvas(bitmap))
    } finally {
        bitmap.recycle()
    }
    root.measure(exactlyW, exactlyH)
    root.layout(0, 0, w, h)
}
