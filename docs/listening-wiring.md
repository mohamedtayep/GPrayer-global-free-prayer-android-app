# Listening tab — what this patch does, and the four lines the reader still needs

Owner of this work: the listening track. Files in the patch are the ones listed at the end.
Nothing here touches translations, `ReaderSheet`, `QuranReaderActivity`, `TafsirSheet`, `Prefs`
or `strings.xml`.

## What is done

1. **The cut the sound follows** — `core/AyahTimeline.kt`
   The timings pack is cut into one segment per verse, in order, and the cut is always
   continuous: a verse ends where the next starts. A verse the pack has no timing for gets its
   share of the room between the timed verses around it, so no second is skipped and none is
   played twice. A surah with more than 15% of its verses missing is reported as *not timed*
   (`isTimed == false`) instead of being cut in the wrong places; the bar then plays it whole
   and says so. The pack's duplicate verse numbers are folded into one, and Al-Fatiha's first
   verse (whose pack row is the basmala) is timed like any other verse.

2. **Playback** — `core/RecitationController.kt`
   - plays the segment, not the file: `seekTo(start)` and the end of the slice stops the verse;
   - `jumpTo(ayah)` moves the sound to a verse and carries on with the same passage;
   - pausing now stops the verse clock, and resuming restarts it from the position the file is
     really at, so a pause in the middle of a verse no longer runs past its end;
   - a speed change re-arms the clock, because the clock runs on wall time;
   - every verse that plays to its end is written to `ListeningProgress`;
   - the verse being played is written as "carry on from here" (only while the sound runs, so
     moving the reader around never moves it);
   - `state.perAyah` is false when the surah is not timed.

3. **What has been heard, and where the listener stopped** — `core/ListeningProgress.kt` (new)
   Per reciter and surah, the verses already heard, stored as ranges (`1-7,9,12-15`) in its own
   preferences file, plus the last verse played and the passage mode.

4. **A download counts only when it is whole** — `core/QuranAudio.kt`
   `isDownloaded` now means: the file exists, is long enough to hold a verse, and starts like an
   MP3 (ID3 tag or frame sync). `download()` checks the length the server promised against the
   length on disk and deletes anything short or not-an-MP3, so a cut-off download is a failed
   download rather than a file the player will try to use. `missingOrBroken(code)` lists the
   surahs of a reciter that are not usable on the device.

5. **The bar** — `ui/RecitationBarView.kt`
   Three ways to listen as three chips: **آية** (the verse on the page), **لآخر السورة** (from
   it to the end of the surah), **مقطع** (a passage picked by hand). Plus a chip that carries on
   from the verse the listener stopped at, and a line that reads `سمعت ٣ من ١١٠ آية` or, when the
   surah is not timed, says so. The mode is remembered.

6. **The page follows the sound** — `ui/RecitationHighlight.kt` (new) + two methods on
   `WrittenPageView`: `holdsVerse()` and `markListened()`/`clearListened()`.

## What the reader screen still needs (four small edits)

`ui/QuranReaderActivity.kt` is the build agent's file, so this is a paste, not a patch.

```kotlin
// 1. a field
private var listening: RecitationHighlight? = null

// 2. once, after controller() exists (end of wireReaderV19 is fine)
private fun attachListening() {
    if (listening != null) return
    listening = RecitationHighlight(
        findViewById(R.id.readerRoot),
        controller(),
        pageOf = { s, a -> QuranPages.pageOf(this, s, a) },
        currentPage = { currentPage },
        turnTo = { s, a -> goToVerseWithoutClosingTheSheet(s, a) }
    ).also { it.attach() }
}

// 3. a tap on a verse: jump while the sound runs, sheet when it does not
view.onAyahClick = { s, a ->
    val state = recitation?.state
    if (state != null && !state.idle) {
        if (s != state.surah) controller().play(s, a, a) else controller().jumpTo(a)
        setChrome(true)
    } else {
        openVerse(s, a)
    }
}

// 4. after a page is rebuilt or turned, repaint its marks
listening?.refresh()

// and on the way out
override fun onDestroy() { listening?.detach(); /* … */ }
```

`goToVerse()` today calls `closeSheet()`, which would shut the tools sheet on every page turn
while listening. The turn callback wants a variant that keeps the sheet open:

```kotlin
internal fun goToVerseWithoutClosingTheSheet(surahNumber: Int, ayahNumber: Int) {
    val target = QuranPages.pageOf(this, surahNumber, ayahNumber)
    currentPage = target.coerceIn(1, QuranPages.PAGE_COUNT)
    verseSurah = surahNumber
    verseAyah = ayahNumber
    pager.setCurrentItem(positionOfPage(currentPage).coerceIn(0, pagerCount() - 1), true)
    updateStatus()
    paintBar()
}
```

## What was verified, and what was not

- `app/src/test/java/com/gprayer/app/ListeningTest.kt` drives the bar with real clicks
  (`performClick` on the mode chips, the play disc and the carry-on chip), reads the store back,
  checks the cut of a timed surah and of an untimed one, checks that a truncated file is not a
  download, and checks the page marks on a real `WrittenPageView`.
- **Not run here**: this box has one CPU and no device, and a full Gradle compile of the module
  takes longer than the run allows. The test above and the compile must be run where the APK is
  built. Nothing in this patch has been through a device click test yet.

## Files

```
app/src/main/java/com/gprayer/app/core/AyahTimeline.kt        (new)
app/src/main/java/com/gprayer/app/core/ListeningProgress.kt   (new)
app/src/main/java/com/gprayer/app/core/RecitationController.kt
app/src/main/java/com/gprayer/app/core/QuranAudio.kt
app/src/main/java/com/gprayer/app/ui/RecitationBarView.kt
app/src/main/java/com/gprayer/app/ui/RecitationHighlight.kt   (new)
app/src/main/java/com/gprayer/app/ui/views/WrittenPageView.kt
app/src/main/res/values/strings_listening.xml                 (new)
app/src/main/res/values-en/strings_listening.xml              (new)
app/src/test/java/com/gprayer/app/ListeningTest.kt            (new)
```
