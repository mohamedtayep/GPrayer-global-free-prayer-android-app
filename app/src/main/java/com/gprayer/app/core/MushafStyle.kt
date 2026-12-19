package com.gprayer.app.core

import android.content.Context
import androidx.annotation.ColorInt
import androidx.core.content.ContextCompat
import com.gprayer.app.R

/**
 * SPEC: the mushaf's own materials, in one place.
 *
 * The printed page is drawn in Canvas, not in XML, so the drawing code cannot read a theme
 * attribute the way a layout can. Both the frame on the page and the paper behind it come from
 * here, and both come from a resource: a colour that is defined once cannot drift between the
 * page, the pager under it and the medallion that carries the page's number.
 */
object MushafStyle {

    /** The one gold: the frame, the cartouche, the index's rings and the ayah's rosette. */
    @ColorInt
    fun gold(context: Context): Int = ContextCompat.getColor(context, R.color.mushaf_gold)

    /** The sheet the page is printed on: warm paper by day, near-black at night. */
    @ColorInt
    fun paper(context: Context, night: Boolean): Int =
        ContextCompat.getColor(
            context,
            if (night) R.color.mushaf_paper_night else R.color.mushaf_paper
        )
}
