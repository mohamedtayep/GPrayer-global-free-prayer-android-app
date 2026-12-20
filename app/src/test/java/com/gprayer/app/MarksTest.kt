package com.gprayer.app

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.gprayer.app.core.ReadingHistory
import com.gprayer.app.core.ReadingMark
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import com.gprayer.app.core.Prefs
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** SPEC: reader v19 — four colours, three labels, kept on the device. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33], qualifiers = "ar-rEG-w411dp-h891dp-xxhdpi")
class MarksTest {

    private val context: Context get() = ApplicationProvider.getApplicationContext()

    /** The reader's own prefs file is shared by the whole run, so each test starts empty. */
    @Before
    fun clearMarks() {
        Prefs.init(context)
        Prefs.cache().edit().remove("reading_marks").commit()
    }

    @Test
    fun aPageIsSavedOnItsOwnAndRemovedAgain() {
        Prefs.cache().edit().remove("reading_page_marks").commit()
        org.junit.Assert.assertFalse(ReadingHistory.hasPageBookmark(context, 42))
        assertTrue(ReadingHistory.togglePageBookmark(context, 42))
        assertTrue(ReadingHistory.hasPageBookmark(context, 42))
        assertEquals(listOf(42), ReadingHistory.pageBookmarks(context).map { it.page })
        org.junit.Assert.assertFalse(ReadingHistory.togglePageBookmark(context, 42))
        org.junit.Assert.assertFalse(ReadingHistory.hasPageBookmark(context, 42))
    }

    @Test
    fun plainMarkGetsBrassAndNoLabel() {
        ReadingHistory.addMark(context, 2, 25)
        val mark = ReadingHistory.markOf(context, 2, 25)
        assertEquals(ReadingMark.COLOR_BRASS, mark?.color)
        assertEquals("", mark?.label)
        assertTrue(ReadingHistory.hasMark(context, 2, 25))
    }

    @Test
    fun allFourColoursAndThreeLabelsRoundTrip() {
        var ayah = 1
        for (color in ReadingMark.MARK_COLORS) {
            for (label in ReadingMark.MARK_LABELS) {
                ReadingHistory.addMark(context, 3, ayah, color, label)
                val mark = ReadingHistory.markOf(context, 3, ayah)
                assertEquals("colour for $label", color, mark?.color)
                assertEquals("label", label, mark?.label)
                ayah++
            }
        }
        assertEquals(12, ReadingHistory.marks(context).count { it.surah == 3 })
    }

    @Test
    fun unknownColourOrLabelFallsBackInsteadOfStoringJunk() {
        ReadingHistory.addMark(context, 4, 5, 0x123456, "nonsense")
        val mark = ReadingHistory.markOf(context, 4, 5)
        assertEquals(ReadingMark.COLOR_BRASS, mark?.color)
        assertEquals("", mark?.label)
    }

    @Test
    fun updateMarkChangesOnlyWhatWasAsked() {
        ReadingHistory.addMark(context, 5, 6, ReadingMark.COLOR_BLUE, "wird")
        ReadingHistory.updateMark(context, 5, 6, color = ReadingMark.COLOR_RED)
        var mark = ReadingHistory.markOf(context, 5, 6)
        assertEquals(ReadingMark.COLOR_RED, mark?.color)
        assertEquals("wird", mark?.label)
        ReadingHistory.updateMark(context, 5, 6, label = "murajaa")
        mark = ReadingHistory.markOf(context, 5, 6)
        assertEquals(ReadingMark.COLOR_RED, mark?.color)
        assertEquals("murajaa", mark?.label)
    }

    @Test
    fun removingAMarkLeavesNothingBehind() {
        ReadingHistory.addMark(context, 6, 7, ReadingMark.COLOR_GREEN, "tadabbur")
        ReadingHistory.removeMark(context, 6, 7)
        assertNull(ReadingHistory.markOf(context, 6, 7))
    }

    @Test
    fun markingTheSameVerseTwiceKeepsOneEntryAndMovesItToTheTop() {
        ReadingHistory.addMark(context, 7, 1, ReadingMark.COLOR_BRASS, "tadabbur")
        ReadingHistory.addMark(context, 7, 2, ReadingMark.COLOR_GREEN, "wird")
        ReadingHistory.addMark(context, 7, 1, ReadingMark.COLOR_RED, "murajaa")
        val marks = ReadingHistory.marks(context)
        assertEquals(2, marks.size)
        assertEquals(7, marks[0].surah)
        assertEquals(1, marks[0].ayah)
        assertEquals(ReadingMark.COLOR_RED, marks[0].color)
        assertEquals("murajaa", marks[0].label)
    }
}
