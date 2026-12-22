p='app/src/main/java/com/gprayer/app/ui/views/WrittenPageView.kt'
s=open(p).read()

# the page's own printed frame: a gold border, corner flourishes, a top band and a page medallion
anchor = """    /** SPEC: 2x, a rounded window over the page, above the finger so the word stays readable. */
    override fun dispatchDraw(canvas: Canvas) {"""
add = '''    // ------------------------------------------------------------------ the printed frame

    /** The frame's paint, kept so the page does not build it on every draw. */
    private val framePaint = android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG)
    private val frameText = android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG)

    /**
     * SPEC (محمد): the page is printed inside a decorated frame - a quiet gold border with
     * flourishes in its corners, the surah and the juz in the top band, and the page's number in
     * a medallion in the foot band. The same shape on every page, in both themes.
     */
    private fun drawFrame(canvas: Canvas) {
        if (width <= 0 || height <= 0) return
        val inset = dp(9f).toFloat()
        val corner = dp(7f).toFloat()
        framePaint.style = android.graphics.Paint.Style.STROKE
        framePaint.strokeWidth = dp(1.4f).toFloat()
        framePaint.color = gold
        framePaint.alpha = 200
        // the outer rule, drawn as four sides with their corners left open for the flourishes
        val left = inset
        val top = inset
        val right = width - inset
        val bottom = height - inset
        canvas.drawLine(left + corner, top, right - corner, top, framePaint)
        canvas.drawLine(left + corner, bottom, right - corner, bottom, framePaint)
        canvas.drawLine(left, top + corner, left, bottom - corner, framePaint)
        canvas.drawLine(right, top + corner, right, bottom - corner, framePaint)
        // the inner hairline, a breath inside the rule
        val inner = inset + dp(3.5f).toFloat()
        framePaint.strokeWidth = dp(0.8f).toFloat()
        framePaint.alpha = 120
        canvas.drawRect(inner, inner, width - inner, height - inner, framePaint)
        framePaint.alpha = 200
        framePaint.strokeWidth = dp(1.4f).toFloat()
        // the corner flourishes: a diamond with two leaves, the same in all four corners
        for (cx in floatArrayOf(left, right)) {
            for (cy in floatArrayOf(top, bottom)) {
                drawFlourish(canvas, cx, cy, corner)
            }
        }
        drawTopBand(canvas, left, right, top)
        drawPageMedallion(canvas, (left + right) / 2f, bottom)
    }

    /** A small gold diamond with two leaves, drawn at one corner of the frame. */
    private fun drawFlourish(canvas: Canvas, cx: Float, cy: Float, size: Float) {
        val path = android.graphics.Path()
        val s = size
        path.moveTo(cx, cy - s)
        path.lineTo(cx + s * 0.62f, cy)
        path.lineTo(cx, cy + s)
        path.lineTo(cx - s * 0.62f, cy)
        path.close()
        framePaint.style = android.graphics.Paint.Style.FILL
        framePaint.alpha = 235
        canvas.drawPath(path, framePaint)
        framePaint.style = android.graphics.Paint.Style.STROKE
        framePaint.strokeWidth = dp(0.8f).toFloat()
        framePaint.alpha = 150
        canvas.drawCircle(cx, cy - s * 1.5f, s * 0.34f, framePaint)
        canvas.drawCircle(cx, cy + s * 1.5f, s * 0.34f, framePaint)
        framePaint.strokeWidth = dp(1.4f).toFloat()
        framePaint.alpha = 200
    }

    /** The surah and the juz, printed inside the frame's own top band. */
    private fun drawTopBand(canvas: Canvas, left: Float, right: Float, top: Float) {
        val context = this.context
        val name = try {
            com.gprayer.app.core.QuranMeta.name(com.gprayer.app.core.QuranPages.surahOfPage(context, page))
        } catch (e: Exception) {
            ""
        }
        val juz = try {
            com.gprayer.app.core.Digits.of(com.gprayer.app.core.QuranPages.juzOfPage(context, page).toString())
        } catch (e: Exception) {
            ""
        }
        if (name.isEmpty()) return
        frameText.typeface = Fonts.bold(context)
        frameText.textSize = dp(11f).toFloat()
        frameText.color = gold
        frameText.textAlign = android.graphics.Paint.Align.CENTER
        val label = if (juz.isEmpty()) name else context.getString(R.string.frame_surah_juz, name, juz)
        val baseline = top + dp(16f)
        canvas.drawText(label, (left + right) / 2f, baseline, frameText)
        // a hairline under the band, broken in the middle by a small diamond
        val y = baseline + dp(5f)
        val mid = (left + right) / 2f
        framePaint.style = android.graphics.Paint.Style.STROKE
        framePaint.strokeWidth = dp(0.7f).toFloat()
        framePaint.alpha = 110
        canvas.drawLine(left + dp(14f), y, mid - dp(9f), y, framePaint)
        canvas.drawLine(mid + dp(9f), y, right - dp(14f), y, framePaint)
        framePaint.style = android.graphics.Paint.Style.FILL
        framePaint.alpha = 200
        val d = dp(3f).toFloat()
        val path = android.graphics.Path()
        path.moveTo(mid, y - d)
        path.lineTo(mid + d, y)
        path.lineTo(mid, y + d)
        path.lineTo(mid - d, y)
        path.close()
        canvas.drawPath(path, framePaint)
        framePaint.style = android.graphics.Paint.Style.STROKE
    }

    /** The page's number in a gold medallion, in the frame's foot band. */
    private fun drawPageMedallion(canvas: Canvas, cx: Float, bottom: Float) {
        val r = dp(11f).toFloat()
        val cy = bottom - dp(6f)
        framePaint.style = android.graphics.Paint.Style.STROKE
        framePaint.strokeWidth = dp(1.1f).toFloat()
        framePaint.alpha = 210
        canvas.drawCircle(cx, cy, r, framePaint)
        framePaint.strokeWidth = dp(0.7f).toFloat()
        framePaint.alpha = 130
        canvas.drawCircle(cx, cy, r * 0.78f, framePaint)
        framePaint.alpha = 210
        framePaint.strokeWidth = dp(1.1f).toFloat()
        frameText.typeface = Fonts.bold(context)
        frameText.textSize = dp(10f).toFloat()
        frameText.color = gold
        frameText.textAlign = android.graphics.Paint.Align.CENTER
        val baseline = cy - (frameText.descent() + frameText.ascent()) / 2f
        canvas.drawText(com.gprayer.app.core.Digits.of(page), cx, baseline, frameText)
    }

    /** SPEC: 2x, a rounded window over the page, above the finger so the word stays readable. */
    override fun dispatchDraw(canvas: Canvas) {'''
assert anchor in s
s = s.replace(anchor, add, 1)

# the frame goes down before the washes and the words
old = """    override fun dispatchDraw(canvas: Canvas) {
        // The washes go down under the letters but over the page's own background, which the
        // view paints before its children: this is the one place both are true.
        paintWashes(canvas)"""
new = """    override fun dispatchDraw(canvas: Canvas) {
        drawFrame(canvas)
        // The washes go down under the letters but over the page's own background, which the
        // view paints before its children: this is the one place both are true.
        paintWashes(canvas)"""
assert old in s
s = s.replace(old, new, 1)

# the words sit inside the frame's bands
s = s.replace("""        setPadding(dp(26f), dp(16f), dp(26f), dp(16f))""",
"""        // SPEC: the words sit inside the printed frame: below its top band, above its foot band
        setPadding(dp(22f), dp(30f), dp(22f), dp(26f))""")
open(p,'w').write(s)
print('frame written')
