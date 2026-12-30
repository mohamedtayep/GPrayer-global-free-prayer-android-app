p='app/src/main/java/com/gprayer/app/ui/views/WrittenPageView.kt'
s=open(p).read()

start = s.index("    /**\n     * SPEC (محمد): every line of the printed page is the same length.")
end = s.index("    /** Puts a known size on the page: the same steps the search ends with, without the search. */")

new = '''    /**
     * SPEC (محمد): the printed page is justified with kashida - the letters themselves are
     * stretched, not the spaces between the words. Each printed line is filled to the sheet's
     * own width by inserting the kashida character at the places Arabic allows it: between two
     * letters that join, never after a letter that does not join forward (ا د ذ ر ز و ء ة ى),
     * never before a letter carrying a shadda, and never inside a mark.
     */
    private fun justifyWithKashida(size: Float, width: Int) {
        val text = content ?: return
        val paint = TextPaint(body.paint)
        paint.textSize = size * resources.displayMetrics.scaledDensity
        val kashida = "\\u0640"
        val kashidaWidth = paint.measureText(kashida)
        if (kashidaWidth <= 0f) return
        val target = (width - dp(2f)).toFloat()
        // the line ranges, split on the print's own hard breaks
        var lineStart = 0
        var lineEnd = 0
        val lines = ArrayList<IntArray>()
        for (i in 0 until text.length) {
            if (text[i] == '\\n') {
                if (i > lineStart) lines.add(intArrayOf(lineStart, i))
                lineStart = i + 1
            }
        }
        if (lineStart < text.length) lines.add(intArrayOf(lineStart, text.length))
        // from the last line backwards, so an insertion never moves a range still to be measured
        for (index in lines.indices.reversed()) {
            val range = lines[index]
            val isLast = index == lines.lastIndex
            val natural = paint.measureText(text, range[0], range[1])
            if (isLast || natural >= target || natural <= 0f) continue
            val needed = ((target - natural) / kashidaWidth).toInt()
            if (needed <= 0) continue
            val spots = kashidaSpots(text, range[0], range[1])
            if (spots.isEmpty()) continue
            // one kashida at each spot, spread evenly, until the line reaches the margin
            val step = (spots.size.toFloat() / needed).coerceAtLeast(1f)
            val chosen = ArrayList<Int>()
            var walk = 0f
            while (walk < spots.size && chosen.size < needed) {
                chosen.add(spots[walk.toInt()])
                walk += step
            }
            for (position in chosen.sortedDescending()) {
                text.insert(position, kashida)
            }
            // a second pass for the rounding the first one leaves behind
            var guard = 0
            while (guard++ < 4) {
                val now = paint.measureText(text, range[0], range[1] + guard - 1)
                if (now >= target - kashidaWidth) break
                val more = kashidaSpots(text, range[0], range[1] + guard - 1)
                if (more.isEmpty()) break
                text.insert(more[more.size / 2], kashida)
            }
        }
        body.setText(text, TextView.BufferType.SPANNABLE)
    }

    /** The positions inside one line where Arabic allows a kashida. */
    private fun kashidaSpots(text: CharSequence, from: Int, to: Int): List<Int> {
        val spots = ArrayList<Int>()
        for (i in (from + 1) until to) {
            val next = text[i]
            if (!isArabicLetter(next) || next == '\\u0621') continue // ء joins nothing
            // the letter before, looking back over any marks
            var back = i - 1
            while (back >= from && !isArabicLetter(text[back])) back--
            if (back < from) continue
            val prev = text[back]
            if (!joinsForward(prev)) continue
            // never before a letter carrying a shadda, and never right at a word's edge
            if (i + 1 < to && text[i + 1] == '\\u0651') continue
            if (i - 1 >= from && text[i - 1] == ' ') continue
            spots.add(i)
        }
        return spots
    }

    private fun isArabicLetter(c: Char): Boolean =
        (c in '\\u0621'..'\\u064A') || c == '\\u0671' || (c in '\\u06A0'..'\\u06FF')

    /** The letters that never join the letter after them, so no kashida may follow them. */
    private fun joinsForward(c: Char): Boolean = c !in "\\u0627\\u0623\\u0625\\u0622\\u062F\\u0630\\u0631\\u0632\\u0648\\u0624\\u0621\\u0629\\u0649"

'''
s = s[:start] + new + s[end:]
s = s.replace("        stretchLinesToWidth(chosen, width)", "        justifyWithKashida(chosen, width)", 1)
open(p,'w').write(s)
print('kashida written')
