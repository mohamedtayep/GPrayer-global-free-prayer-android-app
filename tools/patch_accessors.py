p='app/src/main/java/com/gprayer/app/ui/views/WrittenPageView.kt'
s=open(p).read()

# the loupe keeps its old home: a hold that selects also magnifies, when the reader asked for it
old = """            if (!selectWordAt(downX, downY)) {"""
new = """            if (Prefs.loupe) startLoupe(downX, downY)
            if (!selectWordAt(downX, downY)) {"""
assert old in s
s = s.replace(old, new, 1)

# accessors the gesture tests read
anchor = """    /** The page's zoom and the pan that follows it, for the tests that prove the gesture. */"""
add = """    /** The verse under a page point, for the tests that aim a finger at a verse. */
    internal fun verseAtForTest(x: Float, y: Float): Pair<Int, Int>? =
        verseAt(x, y)?.let { it.surah to it.ayah }

    /** The word the hold picked, empty when nothing is picked. */
    internal fun selectedWordForTest(): String = selectedWord()

    /** The page's zoom and the pan that follows it, for the tests that prove the gesture. */"""
assert anchor in s
s = s.replace(anchor, add, 1)
open(p,'w').write(s)

# the reader says whether the verse sheet is on screen
p2='app/src/main/java/com/gprayer/app/ui/QuranReaderActivity.kt'
t=open(p2).read()
old2 = """    internal fun pageForTest(): Int = currentPage"""
new2 = """    internal fun pageForTest(): Int = currentPage

    /** Whether the verse sheet is on the screen, for the gesture tests. */
    internal fun isVerseSheetOpenForTest(): Boolean = tafsirOverlay != null"""
assert old2 in t
t = t.replace(old2, new2, 1)
open(p2,'w').write(t)
print('accessors added')
