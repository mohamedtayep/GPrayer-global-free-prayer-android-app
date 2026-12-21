package com.gprayer.app

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.gprayer.app.core.AyahNotes
import com.gprayer.app.core.Backup
import com.gprayer.app.core.Prefs
import com.gprayer.app.core.ReadingHistory
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * SPEC: one file carries the reading back - the marks, the notes, the khatma and the place the
 * reader stopped - and importing it puts them back where they were.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [31])
class BackupRoundTripTest {

    @Test
    fun theBackupCarriesMarksNotesKhatmaAndPosition() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        Prefs.init(context)

        ReadingHistory.addMark(context, 2, 255)
        AyahNotes.set(context, 2, 255, "ملاحظة تجريبية")
        Prefs.khatmaPagesDone = 120
        Prefs.khatmaDays = 30
        Prefs.continuePage = 42

        val json = Backup.exportJson(context)
        assertTrue("the backup has no marks", json.contains("reading_marks"))
        assertTrue("the backup has no notes array", json.contains("\"notes\""))
        assertTrue("the note itself is missing from the backup", json.contains("ملاحظة تجريبية"))
        assertTrue("the backup has no khatma", json.contains("khatma_pages_done"))
        assertTrue("the backup has no position", json.contains("continue_page"))

        ReadingHistory.removeMark(context, 2, 255)
        AyahNotes.delete(context, 2, 255)
        Prefs.khatmaPagesDone = 0
        Prefs.continuePage = 0

        val applied = Backup.importJson(context, json)
        assertTrue("the import applied nothing", applied > 0)
        assertEquals("the position did not come back", 42, Prefs.continuePage)
        assertEquals("the khatma did not come back", 120, Prefs.khatmaPagesDone)
        assertEquals("the note did not come back", "ملاحظة تجريبية", AyahNotes.get(context, 2, 255))
        assertTrue(
            "the mark did not come back",
            ReadingHistory.marks(context).any { it.surah == 2 && it.ayah == 255 }
        )
    }
}
