p='app/src/main/java/com/gprayer/app/ui/views/WrittenPageView.kt'
s=open(p).read()

start = s.index("    /**\n     * SPEC (محمد): every line of the printed page is the same length.")
end = s.index("    /** Puts a known size on the page: the same steps the search ends with, without the search. */")
new = '''    /**
     * SPEC (محمد): every line of the printed page is the same length. Each hard-broken line is
     * measured on its own and stretched horizontally to fill the sheet, so no line is shorter
     * than its neighbour. The page's own last line keeps the print's natural width.
     */
    private fun stretchLinesToWidth(size: Float, width: Int) {
        val text = content ?: return
        val paint = TextPaint(body.paint)
        paint.textSize = size * resources.displayMetrics.scaledDensity
        for (span in text.getSpans(0, text.length, ScaleXSpan::class.java)) text.removeSpan(span)
        val room = width.toFloat()
        // the line ranges, split on the print's own hard breaks
        val ranges = ArrayList<IntArray>()
        var lineStart = 0
        for (i in 0 until text.length) {
            if (text[i] == '\\n') {
                if (i > lineStart) ranges.add(intArrayOf(lineStart, i))
                lineStart = i + 1
            }
        }
        if (lineStart < text.length) ranges.add(intArrayOf(lineStart, text.length))
        for ((position, range) in ranges.withIndex()) {
            if (position == ranges.lastIndex) continue // the page's last line stays as printed
            val natural = paint.measureText(text, range[0], range[1])
            if (natural <= 0f || natural >= room) continue
            val scale = (room / natural).coerceIn(1f, 1.6f)
            text.setSpan(ScaleXSpan(scale), range[0], range[1], Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
        }
        body.setText(text, TextView.BufferType.SPANNABLE)
    }

'''
s = s[:start] + new + s[end:]

if 'import android.text.style.ScaleXSpan' not in s:
    s = s.replace('import android.text.SpannableStringBuilder',
                  'import android.text.SpannableStringBuilder\nimport android.text.style.ScaleXSpan', 1)
if 'import android.text.Spanned' not in s:
    s = s.replace('import android.text.SpannableStringBuilder',
                  'import android.text.Spanned\nimport android.text.SpannableStringBuilder', 1)
open(p,'w').write(s)
print('stretch rewritten')
