package com.gprayer.app.ui.views

import android.content.Context
import android.util.AttributeSet
import android.widget.LinearLayout

/**
 * SPEC: reader v19 — the tools sheet is at most 80% of the page, measured from the page it
 * sits in. Doing it in onMeasure keeps it right on the first layout, with no post-layout
 * resize and no dependence on when the parent happens to be measured.
 */
class MaxHeightLayout @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null
) : LinearLayout(context, attrs) {

    /** Fraction of the available height this view may take; 0 means no limit. */
    var maxHeightFraction: Float = 0.8f

    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
        val available = MeasureSpec.getSize(heightMeasureSpec)
        val limit = if (maxHeightFraction > 0f && available > 0) {
            (available * maxHeightFraction).toInt()
        } else {
            available
        }
        val mode = if (limit > 0) MeasureSpec.AT_MOST else MeasureSpec.UNSPECIFIED
        super.onMeasure(
            widthMeasureSpec,
            MeasureSpec.makeMeasureSpec(limit, mode)
        )
    }
}
