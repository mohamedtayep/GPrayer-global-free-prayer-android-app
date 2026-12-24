package com.gprayer.app.ui.views

import android.content.Context
import android.util.AttributeSet
import android.view.View
import android.view.ViewGroup

/**
 * صف أيقونات بيلف لوحده: لو العرض ماكفاش بيكسر لصف تاني، مفيش سكرول أفقي.
 * البالونة بتكبر بس قد الصف الزيادة.
 */
class IconFlowLayout @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null
) : ViewGroup(context, attrs) {

    var gapX: Int = 0
    var gapY: Int = 0

    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
        val width = MeasureSpec.getSize(widthMeasureSpec)
        val limit = if (MeasureSpec.getMode(widthMeasureSpec) == MeasureSpec.UNSPECIFIED) Int.MAX_VALUE else width
        var x = 0
        var rowHeight = 0
        var total = 0
        for (i in 0 until childCount) {
            val child = getChildAt(i)
            if (child.visibility == View.GONE) continue
            measureChild(child, MeasureSpec.makeMeasureSpec(limit, MeasureSpec.AT_MOST), heightMeasureSpec)
            val w = child.measuredWidth
            val h = child.measuredHeight
            if (x > 0 && x + gapX + w > limit) {
                total += rowHeight + gapY
                x = 0
                rowHeight = 0
            }
            if (x > 0) x += gapX
            x += w
            rowHeight = maxOf(rowHeight, h)
        }
        total += rowHeight
        setMeasuredDimension(
            if (MeasureSpec.getMode(widthMeasureSpec) == MeasureSpec.UNSPECIFIED) x else width,
            total + paddingTop + paddingBottom
        )
    }

    override fun onLayout(changed: Boolean, l: Int, t: Int, r: Int, b: Int) {
        val limit = r - l - paddingLeft - paddingRight
        val rtl = layoutDirection == View.LAYOUT_DIRECTION_RTL
        var x = 0
        var y = paddingTop
        var rowHeight = 0
        var index = 0
        val children = (0 until childCount).map { getChildAt(it) }.filter { it.visibility != View.GONE }
        // في RTL بنمشي من اليمين للشمال
        var rowStart = 0
        val rows = ArrayList<List<View>>()
        var current = ArrayList<View>()
        for (child in children) {
            val w = child.measuredWidth
            if (x > 0 && x + gapX + w > limit) {
                rows.add(current)
                current = ArrayList()
                y += rowHeight + gapY
                x = 0
                rowHeight = 0
            }
            if (x > 0) x += gapX
            current.add(child)
            x += w
            rowHeight = maxOf(rowHeight, child.measuredHeight)
            index++
        }
        if (current.isNotEmpty()) rows.add(current)
        var top = paddingTop
        for (row in rows) {
            val rowWidth = row.sumOf { it.measuredWidth } + gapX * (row.size - 1)
            var left = if (rtl) (r - l - paddingRight - rowWidth) else paddingLeft
            for (child in row) {
                val cw = child.measuredWidth
                child.layout(left, top, left + cw, top + child.measuredHeight)
                left += cw + gapX
            }
            top += row.maxOf { it.measuredHeight } + gapY
        }
    }
}
