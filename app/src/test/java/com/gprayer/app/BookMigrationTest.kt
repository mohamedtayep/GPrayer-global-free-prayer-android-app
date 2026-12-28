package com.gprayer.app

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.gprayer.app.core.BookMigration
import com.gprayer.app.core.Prefs
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * SPEC: the reader's place follows the text when a book's pages are re-ordered, once, and a place
 * that cannot be placed is left alone.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33])
class BookMigrationTest {

    @Test
    fun theOldPlaceMovesWithTheTextItBelongsTo() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        Prefs.init(context)
        // the reader was on old page 1, which is hadith 680 in reading order
        Prefs.setBookPage("riyad", 1)
        BookMigration.apply(context)
        assertEquals("old page 1 is the 680th page of the corrected order", 680, Prefs.bookPage("riyad"))
    }

    @Test
    fun itRunsOnlyOnce() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        Prefs.init(context)
        Prefs.setBookPage("riyad", 1)
        BookMigration.apply(context)
        val moved = Prefs.bookPage("riyad")
        // the reader reads on, then the app starts again: the fix must not move them a second time
        Prefs.setBookPage("riyad", 42)
        BookMigration.apply(context)
        assertEquals("the second start leaves the reader where they are", 42, Prefs.bookPage("riyad"))
        assertEquals(680, moved)
    }
}
