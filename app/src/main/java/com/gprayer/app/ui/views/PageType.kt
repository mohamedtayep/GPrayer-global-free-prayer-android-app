package com.gprayer.app.ui.views

/**
 * SPEC: the size of the page's type.
 *
 * Two things decide it, in this order: the sheet's own width (a wide screen sets a bigger page, a
 * narrow one a smaller page) and the reader's choice from the size row. The printed page's line
 * count is the ceiling - the page is never pushed out of the screen to make the type bigger, so a
 * page the print already fills cannot grow past the size at which it still fits.
 */
internal object PageType {

    /** How much of the sheet's width one line of the page's type takes. */
    private const val WIDTH_SHARE = 0.063f

    /** The size the sheet's width asks for, before the fit has a say. */
    fun base(widthDp: Float): Float = (widthDp * WIDTH_SHARE).coerceIn(14f, 40f)

    /**
     * The size the page is really drawn at.
     *
     * [fitMax] is the largest size at which the printed page still fits the space it has, so it is
     * a ceiling and never a target. [scale] is the reader's choice: below one it always shrinks the
     * page, above one it grows it as far as the ceiling allows.
     */
    fun target(base: Float, fitMax: Float, scale: Float): Float {
        val medium = if (fitMax > 0f) minOf(base, fitMax) else base
        val wanted = when {
            scale < 1f -> medium * scale
            scale > 1f -> minOf(fitMax.takeIf { it > 0f } ?: Float.MAX_VALUE, medium * scale)
            else -> medium
        }
        return wanted.coerceIn(5f, 96f)
    }
}
