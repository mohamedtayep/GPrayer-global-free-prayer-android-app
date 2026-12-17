package com.gprayer.app.ui

import android.content.Context
import android.graphics.drawable.GradientDrawable

/** Shapes shared by the screens, so buttons and selected rows match the cards around them. */
object Ui {

    /** A filled pill: every button in the app uses this instead of a flat rectangle. */
    fun rounded(context: Context, fill: Int, radiusDp: Float = 18f, stroke: Int? = null): GradientDrawable {
        val density = context.resources.displayMetrics.density
        return GradientDrawable().apply {
            shape = GradientDrawable.RECTANGLE
            cornerRadius = radiusDp * density
            setColor(fill)
            if (stroke != null) setStroke((density).toInt().coerceAtLeast(1), stroke)
        }
    }
}
