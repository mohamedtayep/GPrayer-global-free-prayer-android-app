package com.gprayer.app.ui.views

import android.content.Context
import android.util.AttributeSet
import android.widget.LinearLayout

/** A card that is exactly as tall as it is wide, so a grid of them stays square. */
class SquareLayout @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null
) : LinearLayout(context, attrs) {

    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
        val side = MeasureSpec.getSize(widthMeasureSpec)
        super.onMeasure(
            widthMeasureSpec,
            MeasureSpec.makeMeasureSpec(side, MeasureSpec.EXACTLY)
        )
    }
}
