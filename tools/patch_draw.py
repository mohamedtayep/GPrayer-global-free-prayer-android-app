p='app/src/main/java/com/gprayer/app/ui/views/WrittenPageView.kt'
s=open(p).read()

old = """    /** SPEC: 2x, a rounded window over the page, above the finger so the word stays readable. */
    override fun dispatchDraw(canvas: Canvas) {
        val zoomSave = canvas.save()
        canvas.translate(panX, panY)
        canvas.scale(pageZoom, pageZoom)
        // The washes go down under the letters but over the page's own background, which the
        // view paints before its children: this is the one place both are true.
        paintWashes(canvas)
        super.dispatchDraw(canvas)
        canvas.restoreToCount(zoomSave)"""
new = """    /**
     * SPEC: the zoom is the page's own, so it wraps everything the page draws - the printed
     * sheet and its text - and the loupe is drawn after it, at the screen's own scale.
     */
    override fun draw(canvas: Canvas) {
        val zoomSave = canvas.save()
        canvas.translate(panX, panY)
        canvas.scale(pageZoom, pageZoom)
        super.draw(canvas)
        canvas.restoreToCount(zoomSave)
        paintLoupe(canvas)
    }

    /** SPEC: 2x, a rounded window over the page, above the finger so the word stays readable. */
    override fun dispatchDraw(canvas: Canvas) {
        // The washes go down under the letters but over the page's own background, which the
        // view paints before its children: this is the one place both are true.
        paintWashes(canvas)
        super.dispatchDraw(canvas)
    }

    /** The magnified window itself, at the screen's scale, after the page has been drawn. */
    private fun paintLoupe(canvas: Canvas) {"""
assert old in s
s = s.replace(old, new, 1)
open(p,'w').write(s)
print('draw split')
