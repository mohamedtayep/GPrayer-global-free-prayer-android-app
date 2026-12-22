p='app/src/main/java/com/gprayer/app/ui/views/WrittenPageView.kt'
s=open(p).read()

start = s.index("    private fun justifyWithKashida(size: Float, width: Int) {")
end = s.index("    /** The positions inside one line where Arabic allows a kashida. */")

new = '''    private fun justifyWithKashida(size: Float, width: Int) {
        val text = content ?: return
        val paint = TextPaint(body.paint)
        paint.textSize = size * resources.displayMetrics.scaledDensity
        val kashida = "\\u0640"
        val kashidaWidth = paint.measureText(kashida)
        if (kashidaWidth <= 0f) return
        val target = (width - dp(2f)).toFloat()
        // the line ranges, split on the print's own hard breaks
        val lines = ArrayList<IntArray>()
        var lineStart = 0
        for (i in 0 until text.length) {
            if (text[i] == '\\n') {
                if (i > lineStart) lines.add(intArrayOf(lineStart, i))
                lineStart = i + 1
            }
        }
        if (lineStart < text.length) lines.add(intArrayOf(lineStart, text.length))
        // from the last line backwards, so an insertion never moves a line still to be measured
        for (index in lines.indices.reversed()) {
            if (index == lines.lastIndex) continue // the page's own last line stays as printed
            var lineEnd = lines[index][1]
            val lineFrom = lines[index][0]
            var guard = 0
            while (guard++ < 10) {
                val natural = paint.measureText(text, lineFrom, lineEnd)
                if (natural >= target - kashidaWidth * 0.5f) break
                val spots = kashidaSpots(text, lineFrom, lineEnd)
                if (spots.isEmpty()) break
                val needed = (((target - natural) / kashidaWidth).toInt()).coerceAtLeast(1)
                if (needed > spots.size) {
                    for (position in spots.sortedDescending()) {
                        text.insert(position, kashida)
                        lineEnd++
                    }
                    continue
                }
                // spread the needed kashidas evenly along the line
                val step = spots.size.toFloat() / needed
                val chosen = ArrayList<Int>()
                var walk = 0f
                while (walk < spots.size && chosen.size < needed) {
                    chosen.add(spots[walk.toInt()])
                    walk += step
                }
                for (position in chosen.sortedDescending()) {
                    text.insert(position, kashida)
                    lineEnd++
                }
            }
        }
        body.setText(text, TextView.BufferType.SPANNABLE)
    }

'''
s = s[:start] + new + s[end:]
open(p,'w').write(s)
print('kashida loop rewritten')
