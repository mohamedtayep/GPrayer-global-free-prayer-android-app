p='app/src/main/java/com/gprayer/app/core/Prefs.kt'
s=open(p).read()
old = """    /** The type size of the large reading mode, in sp - the system's own font size scales it. */
    var quranLargeSize: Int
        get() = p().getInt("quran_large_size", 26).coerceIn(20, 44)
        set(value) = p().edit().putInt("quran_large_size", value.coerceIn(20, 44)).apply()"""
new = """    /** The type size of the large reading mode, in sp - the system's own font size scales it. */
    var quranLargeSize: Int
        get() = p().getInt("quran_large_size", 26).coerceIn(20, 44)
        set(value) = p().edit().putInt("quran_large_size", value.coerceIn(20, 44)).apply()

    /** Whether the reader chose the large mode's size, or the screen still sets it. */
    var quranLargeSizeSet: Boolean
        get() = p().getBoolean("quran_large_size_set", false)
        set(value) = p().edit().putBoolean("quran_large_size_set", value).apply()"""
assert old in s
s = s.replace(old, new, 1)
open(p,'w').write(s)

p2='app/src/main/java/com/gprayer/app/ui/QuranReaderActivity.kt'
t=open(p2).read()

old_col = """        val column = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(18f), dp(10f), dp(18f), dp(96f))
        }"""
new_col = """        // SPEC: the text fills the sheet - a small calculated margin, not a block in the middle
        val column = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(14f), dp(6f), dp(14f), dp(88f))
        }
        // SPEC: the type size comes from the screen's own width until the reader chooses one
        val widthDp = resources.displayMetrics.widthPixels / resources.displayMetrics.density
        val autoSize = (widthDp * 0.062f).coerceIn(20f, 34f).toInt()
        val typeSize = if (Prefs.quranLargeSizeSet) Prefs.quranLargeSize else autoSize"""
assert old_col in t
t = t.replace(old_col, new_col, 1)

old_verse = """                setTextSize(android.util.TypedValue.COMPLEX_UNIT_SP, Prefs.quranLargeSize.toFloat())
                setTextColor(palette.text)
                typeface = Fonts.mushaf(this@QuranReaderActivity)
                setLineSpacing(dp(12f).toFloat(), 1.6f)
                setPadding(0, dp(16f), 0, dp(16f))
                textDirection = View.TEXT_DIRECTION_RTL"""
new_verse = """                setTextSize(android.util.TypedValue.COMPLEX_UNIT_SP, typeSize.toFloat())
                setTextColor(palette.text)
                typeface = Fonts.mushaf(this@QuranReaderActivity)
                setLineSpacing(dp(6f).toFloat(), 1.45f)
                setPadding(0, dp(20f), 0, dp(20f))
                textDirection = View.TEXT_DIRECTION_RTL
                // SPEC: the lines are justified to both edges, the way the printed page sets them
                if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.O) {
                    justificationMode = android.text.Layout.JUSTIFICATION_MODE_INTER_WORD
                }
                gravity = android.view.Gravity.START or android.view.Gravity.CENTER_VERTICAL
                layoutParams = LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT
                )"""
assert old_verse in t
t = t.replace(old_verse, new_verse, 1)

old_btn = """            setOnClickListener {
                Prefs.quranLargeSize = Prefs.quranLargeSize + delta
                applyReadingMode()
            }"""
new_btn = """            setOnClickListener {
                Prefs.quranLargeSize = typeSize + delta
                Prefs.quranLargeSizeSet = true
                applyReadingMode()
            }"""
assert old_btn in t
t = t.replace(old_btn, new_btn, 1)
open(p2,'w').write(t)
print('large reading sized and justified')
