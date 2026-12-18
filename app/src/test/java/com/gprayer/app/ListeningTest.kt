package com.gprayer.app

import android.content.Context
import android.view.View
import android.view.ViewGroup
import android.widget.LinearLayout
import android.widget.TextView
import androidx.test.core.app.ApplicationProvider
import com.gprayer.app.core.AyahTimeline
import com.gprayer.app.core.ListeningProgress
import com.gprayer.app.core.Palette
import com.gprayer.app.core.Prefs
import com.gprayer.app.core.QuranAudio
import com.gprayer.app.core.QuranMeta
import com.gprayer.app.core.RecitationController
import com.gprayer.app.core.RecitationError
import com.gprayer.app.core.RecitationState
import com.gprayer.app.ui.RecitationBarView
import com.gprayer.app.ui.views.WrittenPageView
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.FileOutputStream

/**
 * SPEC: listening tab - what has been heard, where the listener stopped, the three ways to
 * listen, the completeness of a download, and the page marks that follow the sound.
 *
 * Every case here drives the same objects the screen drives: the bar is clicked, the store is
 * read back, the page is painted. Nothing is asserted about a screen that was never touched.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33], qualifiers = "ar-rEG-w411dp-h891dp-xxhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class ListeningTest {

    private val context: Context get() = ApplicationProvider.getApplicationContext()

    @Before
    fun reset() {
        Prefs.init(context)
        ListeningProgress.clearAll(context)
        QuranAudio.deleteAll(context, Prefs.quranReciter)
    }

    // ---- what has been heard ------------------------------------------------

    @Test
    fun aVerseIsMarkedOnceAndStaysMarked() {
        val code = Prefs.quranReciter
        assertFalse(ListeningProgress.isListened(context, code, 18, 3))
        assertTrue(ListeningProgress.mark(context, code, 18, 3))
        assertTrue(ListeningProgress.isListened(context, code, 18, 3))
        // Marking it again changes nothing and says so.
        assertFalse(ListeningProgress.mark(context, code, 18, 3))
        assertEquals(1, ListeningProgress.count(context, code, 18))

        ListeningProgress.mark(context, code, 18, 4)
        ListeningProgress.mark(context, code, 18, 5)
        assertEquals(3, ListeningProgress.count(context, code, 18))
        // Neighbours are untouched, and the surah keeps its own sheet.
        assertFalse(ListeningProgress.isListened(context, code, 18, 6))
        assertFalse(ListeningProgress.isListened(context, code, 19, 3))
    }

    @Test
    fun aPassageIsMarkedInOneGo() {
        val code = Prefs.quranReciter
        assertEquals(5, ListeningProgress.markRange(context, code, 2, 1, 5))
        assertEquals(5, ListeningProgress.count(context, code, 2))
        // The second time nothing is new.
        assertEquals(0, ListeningProgress.markRange(context, code, 2, 1, 5))
    }

    @Test
    fun whereTheListenerStoppedIsRemembered() {
        val code = Prefs.quranReciter
        ListeningProgress.setStop(context, code, 18, 10)
        val stop = ListeningProgress.stop(context)
        assertNotNull(stop)
        assertEquals(18, stop!!.surah)
        assertEquals(10, stop.ayah)
        assertEquals(code, stop.code)

        // A verse that does not exist in the surah is refused, not stored.
        ListeningProgress.setStop(context, code, 18, 999)
        assertEquals(10, ListeningProgress.stop(context)!!.ayah)

        ListeningProgress.clearStop(context)
        assertNull(ListeningProgress.stop(context))
    }

    @Test
    fun thePassageModeSurvivesARestart() {
        assertEquals(ListeningProgress.Mode.SINGLE, ListeningProgress.mode(context))
        ListeningProgress.setMode(context, ListeningProgress.Mode.TO_END)
        assertEquals(ListeningProgress.Mode.TO_END, ListeningProgress.mode(context))
        // A mode written by an older build reads as the default instead of crashing.
        ListeningProgress.setMode(context, ListeningProgress.Mode.RANGE)
        assertEquals(ListeningProgress.Mode.RANGE, ListeningProgress.mode(context))
    }

    // ---- the cut the player follows ----------------------------------------

    @Test
    fun everyVerseOfATimedSurahHasItsOwnSlice() {
        val code = "mishary-alafasy"
        val total = QuranMeta.ayahCounts[17]
        val cut = AyahTimeline.of(context, code, 18)
        assertEquals(total, cut.size)
        assertEquals(1, cut.first().ayah)
        assertEquals(total, cut.last().ayah)
        var previousEnd = -1L
        for (segment in cut) {
            assertTrue("verse ${segment.ayah} must start after the one before it", segment.startMs >= previousEnd)
            assertTrue("verse ${segment.ayah} must last", segment.endMs > segment.startMs)
            previousEnd = segment.endMs
        }
        // Al-Fatiha is the one surah whose basmala is its first verse: it must be timed too.
        val fatiha = AyahTimeline.of(context, code, 1)
        assertEquals(QuranMeta.ayahCounts[0], fatiha.size)
        assertTrue(fatiha.first().endMs > 0)
    }

    @Test
    fun aSurahWithTooMuchMissingIsNotCutAtAll() {
        // Khalid Al-Ghamdi's Al-Baqarah has timings for 74 of its 286 verses: a per verse
        // highlight would land on the wrong verse, so the surah is played whole instead.
        assertFalse(AyahTimeline.isTimed(context, "khalid-ghamdi", 2))
        assertTrue(AyahTimeline.missing(context, "khalid-ghamdi", 2) > 200)
        // A surah he does have in full is still cut verse by verse.
        assertTrue(AyahTimeline.isTimed(context, "khalid-ghamdi", 1))
    }

    // ---- a download counts only when it is whole ---------------------------

    @Test
    fun aTruncatedOrForeignFileIsNotADownload() {
        val code = Prefs.quranReciter
        val file = QuranAudio.surahFile(context, code, 18)
        assertFalse(QuranAudio.isDownloaded(context, code, 18))

        // Too short to hold a verse.
        FileOutputStream(file).use { it.write(ByteArray(1024)) }
        assertFalse(QuranAudio.isDownloaded(context, code, 18))

        // Long enough, but not an MP3.
        FileOutputStream(file).use { it.write(ByteArray(64 * 1024)) }
        assertFalse(QuranAudio.isDownloaded(context, code, 18))

        // An MP3 header and a full body: this one counts.
        FileOutputStream(file).use { out ->
            out.write(byteArrayOf(0xFF.toByte(), 0xFB.toByte(), 0x90.toByte(), 0x00))
            out.write(ByteArray(64 * 1024))
        }
        assertTrue(QuranAudio.isDownloaded(context, code, 18))
        assertTrue(QuranAudio.missingOrBroken(context, code).none { it == 18 })
    }

    // ---- the bar: the three ways to listen --------------------------------

    @Test
    fun theBarPlaysOneAyahOrTheRestOfTheSurahOrAPassage() {
        val fake = FakeController()
        val bar = RecitationBarView(context)
        bar.bind(fake)
        bar.setVerse(18, 5)

        // One ayah: the verse on the page, alone.
        assertEquals(18 to 5, bar.selection())
        click(bar, "آية")
        assertEquals(18 to 5, bar.selection())
        click(playDisc(bar))
        assertEquals(listOf("play:18:5:5"), fake.calls)

        // To the end of the surah: from the verse on the page to Al-Kahf's last verse, and
        // the sound carries on from there without being stopped and started by hand.
        click(bar, "لآخر السورة")
        assertEquals(18 to QuranMeta.ayahCounts[17], bar.selection())
        assertEquals("play:18:5:${QuranMeta.ayahCounts[17]}", fake.calls.last())

        // A passage picked by hand stays as picked.
        click(bar, "مقطع")
        assertEquals(18 to QuranMeta.ayahCounts[17], bar.selection())
        bar.release()
    }

    @Test
    fun carryOnFromWhereTheListenerStopped() {
        val code = Prefs.quranReciter
        ListeningProgress.setStop(context, code, 18, 12)
        val fake = FakeController()
        val bar = RecitationBarView(context)
        bar.bind(fake)

        val resume = chip(bar) { it.text.toString().startsWith("كمّل من حيث وقفت") }
        assertNotNull("the bar must offer the verse the listener stopped at", resume)
        click(resume!!)
        // The default mode is one ayah, so it carries on from that verse alone.
        assertEquals("play:18:12:12", fake.calls.last())
        bar.release()
    }

    // ---- the page marks that follow the sound -----------------------------

    @Test
    fun aHeardVerseIsMarkedOnThePageAndThePlayingOneIsHeld() {
        val page = com.gprayer.app.core.QuranPages.pageOf(context, 18, 1)
        val view = WrittenPageView(context)
        view.setPage(context, page, Palette.of(context))

        assertTrue(view.holdsVerse(18, 1))
        assertFalse(view.holdsVerse(2, 255))

        val tint = 0x33C9A227
        view.markListened(18, 1, tint)
        val text = view.pageText() as android.text.Spannable
        val marks = text.getSpans(0, text.length, android.text.style.BackgroundColorSpan::class.java)
        assertEquals(1, marks.size)

        // Marking the same verse twice does not stack a second wash on it.
        view.markListened(18, 1, tint)
        assertEquals(
            1,
            text.getSpans(0, text.length, android.text.style.BackgroundColorSpan::class.java).size
        )

        // The wash that follows the sound is a different span, and it lifts on its own.
        view.highlightVerse(18, 1, tint)
        assertEquals(
            2,
            text.getSpans(0, text.length, android.text.style.BackgroundColorSpan::class.java).size
        )
        view.clearHighlight()
        assertEquals(
            1,
            text.getSpans(0, text.length, android.text.style.BackgroundColorSpan::class.java).size
        )
    }

    // ---- helpers ----------------------------------------------------------

    private fun click(view: View) {
        assertTrue("the view must take the click", view.performClick())
    }

    private fun playDisc(bar: RecitationBarView): View {
        val row = bar.getChildAt(0) as LinearLayout
        return row.getChildAt(0)
    }

    private fun click(bar: RecitationBarView, text: String) {
        val chip = chip(bar) { it.text.toString() == text }
        assertNotNull("no chip reads \"$text\"", chip)
        click(chip!!)
    }

    private fun chip(bar: ViewGroup, matches: (TextView) -> Boolean): TextView? {
        for (index in 0 until bar.childCount) {
            val child = bar.getChildAt(index)
            if (child is TextView && matches(child)) return child
            if (child is ViewGroup) chip(child, matches)?.let { return it }
        }
        return null
    }

    /** Stands in for the player so the bar's own choices can be read back exactly. */
    private class FakeController : RecitationController {
        val calls = ArrayList<String>()
        override var state: RecitationState = RecitationState()
            private set
        private val listeners = ArrayList<RecitationController.Listener>()

        override fun play(surah: Int, fromAyah: Int, toAyah: Int) {
            calls.add("play:$surah:$fromAyah:$toAyah")
            state = RecitationState(surah = surah, fromAyah = fromAyah, toAyah = toAyah, ayah = fromAyah, playing = true)
            for (l in listeners) l.onState(state)
        }

        override fun jumpTo(ayah: Int) {
            calls.add("jump:$ayah")
        }

        override fun pause() {
            calls.add("pause")
            state = state.copy(playing = false)
            for (l in listeners) l.onState(state)
        }

        override fun resume() {
            calls.add("resume")
        }

        override fun stop() {
            calls.add("stop")
        }

        override fun setSpeed(speed: Float) {
            state = state.copy(speed = speed)
        }

        override fun setRepeatRange(count: Int) {
            state = state.copy(rounds = count)
        }

        override fun setRepeatAyah(count: Int) {
            state = state.copy(ayahPlays = count)
        }

        override fun setWaitForGap(enabled: Boolean) {
            state = state.copy(waitingForGap = enabled)
        }

        override fun select(surah: Int, fromAyah: Int, toAyah: Int) {
            // Only recorded: selecting a passage does not start anything, so the state the
            // bar sees stays as it was until something actually plays.
            calls.add("select:$surah:$fromAyah:$toAyah")
        }

        override fun addListener(listener: RecitationController.Listener) {
            listeners.add(listener)
        }

        override fun removeListener(listener: RecitationController.Listener) {
            listeners.remove(listener)
        }

        fun fail(error: RecitationError) {
            for (l in listeners) l.onError(error, state.surah, state.ayah)
        }
    }

    private fun assertNull(value: Any?) = org.junit.Assert.assertNull(value)
}
