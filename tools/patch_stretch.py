p='app/src/main/java/com/gprayer/app/ui/views/WrittenPageView.kt'
s=open(p).read()

# after the size is chosen, every printed line is stretched to the full width, evenly
old = """        val drawn = layoutAt(chosen)
        val slack = (height - drawn.height).coerceAtLeast(0)
        val gaps = (drawn.lineCount - 1).coerceAtLeast(1)
        val extra = (slack / gaps).coerceIn(0, dp(60f))
        body.setLineSpacing(extra.toFloat(), 1f)"""
new = """        val drawn = layoutAt(chosen)
        val slack = (height - drawn.height).coerceAtLeast(0)
        val gaps = (drawn.lineCount - 1).coerceAtLeast(1)
        val extra = (slack / gaps).coerceIn(0, dp(60f))
        body.setLineSpacing(extra.toFloat(), 1f)
        // SPEC: the print's lines are all one width. Each printed line is stretched to the sheet's
        // own width, so no line is shorter than its neighbour - the last line of the page aside.
        stretchLinesToWidth(chosen, width)"""
assert old in s
s = s.replace(old, new, 1)

anchor = """    /** Puts a known size on the page: the same steps the search ends with, without the search. */"""
add = """    /**
     * SPEC (محمد): every line of the printed page is the same length. Each hard-broken line is
     * measured on its own and stretched horizontally to fill the sheet, so the page reads as a
     * printed page and not as a block of ragged lines. The page's last line is left alone.
     */
    private fun stretchLinesToWidth(size: Float, width: Int) {
        val text = content ?: return
        val paint = TextPaint(body.paint)
        paint.textSize = size * resources.displayMetrics.scaledDensity
        val spans = text.getSpans(0, text.length, ScaleXSpan::class.java)
        for (span in spans) text.removeSpan(span)
        val room = width.toFloat()
        var start = 0
        var index = 0
        var lastEnd = 0
        while (index <= text.length) {
            if (index == text.length || text[index] == '\\n') {
                if (index > start) {
                    val natural = paint.measureText(text, start, index)
                    if (natural > 0f && natural < room) {
                        val scale = (room / natural).coerceIn(1f, 1.6f)
                        // the page's own last line keeps the print's natural width
                        val isLast = index == text.length || text.indexOf('\\n', index + 1) < 0
                        if (!isLast) text.setSpan(
                            ScaleXSpan(scale), start, index, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE
                        )
                    }
                }
                start = index + 1
            }
            index++
        }
        lastEnd = text.length
        if (lastEnd >= 0) body.setText(text, TextView.BufferType.SPANNABLE)
    }

    /** Puts a known size on the page: the same steps the search ends with, without the search. */"""
assert anchor in s
s = s.replace(anchor, add, 1)
open(p,'w').write(s)
print('stretch added')
