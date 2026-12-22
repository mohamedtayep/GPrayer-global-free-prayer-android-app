p='app/src/main/java/com/gprayer/app/ui/views/WrittenPageView.kt'
s=open(p).read()

# a point on the finger is a point on the printed page once the zoom and pan are taken off
helper = """    /** The word under a touch: from the space before it to the space after it. */
    private fun selectWordAt(x: Float, y: Float): Boolean {
        val text = content ?: return false
        val offset = body.getOffsetForPosition(x, y).coerceIn(0, text.length)"""
new_helper = """    /** A finger point, turned into the page's own point once the zoom and the pan are off it. */
    private fun pageX(x: Float): Float = (x - panX) / pageZoom
    private fun pageY(y: Float): Float = (y - panY) / pageZoom

    /** The word under a touch: from the space before it to the space after it. */
    private fun selectWordAt(x: Float, y: Float): Boolean {
        val text = content ?: return false
        val offset = body.getOffsetForPosition(pageX(x), pageY(y)).coerceIn(0, text.length)"""
assert helper in s
s = s.replace(helper, new_helper, 1)

old_extend = """        val offset = body.getOffsetForPosition(x, y).coerceIn(0, text.length)
        val start = if (offset < wordStart) {"""
new_extend = """        val offset = body.getOffsetForPosition(pageX(x), pageY(y)).coerceIn(0, text.length)
        val start = if (offset < wordStart) {"""
assert old_extend in s
s = s.replace(old_extend, new_extend, 1)

# the verse under the finger, in page coordinates
old_verse = """        val localX = x - body.left - body.compoundPaddingLeft
        val localY = y - body.top - body.extendedPaddingTop"""
new_verse = """        val localX = pageX(x) - body.left - body.compoundPaddingLeft
        val localY = pageY(y) - body.top - body.extendedPaddingTop"""
assert old_verse in s
s = s.replace(old_verse, new_verse, 1)

# the drag that extends a verse selection
old_drag = """                        val span = verseAt(body.getOffsetForPosition(event.x, event.y))"""
new_drag = """                        val span = verseAt(body.getOffsetForPosition(pageX(event.x), pageY(event.y)))"""
assert old_drag in s
s = s.replace(old_drag, new_drag, 1)

# the hold falls back to the verse under the finger, also in page coordinates
old_holdverse = """                val verse = verseAt(body.getOffsetForPosition(downX, downY))"""
new_holdverse = """                val verse = verseAt(body.getOffsetForPosition(pageX(downX), pageY(downY)))"""
assert old_holdverse in s
s = s.replace(old_holdverse, new_holdverse, 1)

# GradientDrawable for the chip
if 'import android.graphics.drawable.GradientDrawable' not in s:
    s = s.replace('import android.graphics.Canvas', 'import android.graphics.Canvas\nimport android.graphics.drawable.GradientDrawable', 1)

open(p,'w').write(s)
print('coordinates mapped')
