p='app/src/main/java/com/gprayer/app/ui/views/WrittenPageView.kt'
s=open(p).read()
old = """        setPadding(dp(18f), dp(44f), dp(18f), dp(96f))
        breakStrategy = Layout.BREAK_STRATEGY_SIMPLE
        hyphenationFrequency = Layout.HYPHENATION_FREQUENCY_NONE
        letterSpacing = 0f
        if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.O) {
            justificationMode = Layout.JUSTIFICATION_MODE_NONE
        }"""
new = """        // SPEC: the printed sheet's own margins, and no room kept for a bar that is not there
        setPadding(dp(26f), dp(16f), dp(26f), dp(16f))
        breakStrategy = Layout.BREAK_STRATEGY_SIMPLE
        hyphenationFrequency = Layout.HYPHENATION_FREQUENCY_NONE
        letterSpacing = 0f
        // SPEC: the print justifies its lines: every line reaches both edges and the words
        // share the room between them, which is what makes the page read as a printed page.
        if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.O) {
            justificationMode = Layout.JUSTIFICATION_MODE_INTER_WORD
        }"""
assert old in s
s = s.replace(old, new, 1)

old2 = """            return StaticLayout.Builder.obtain(text, 0, text.length, paint, width)
                .setLineSpacing(0f, 1f)
                .setAlignment(Layout.Alignment.ALIGN_CENTER)
                .setBreakStrategy(Layout.BREAK_STRATEGY_SIMPLE)
                .setHyphenationFrequency(Layout.HYPHENATION_FREQUENCY_NONE)
                .build()"""
new2 = """            val builder = StaticLayout.Builder.obtain(text, 0, text.length, paint, width)
                .setLineSpacing(0f, 1f)
                .setAlignment(Layout.Alignment.ALIGN_NORMAL)
                .setBreakStrategy(Layout.BREAK_STRATEGY_SIMPLE)
                .setHyphenationFrequency(Layout.HYPHENATION_FREQUENCY_NONE)
            if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.O) {
                builder.setJustificationMode(Layout.JUSTIFICATION_MODE_INTER_WORD)
            }
            return builder.build()"""
assert old2 in s
s = s.replace(old2, new2, 1)
open(p,'w').write(s)
print('justified')
