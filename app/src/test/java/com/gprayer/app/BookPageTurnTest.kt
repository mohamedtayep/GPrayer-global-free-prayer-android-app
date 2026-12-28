package com.gprayer.app

import android.content.Intent
import android.text.Spanned
import android.text.style.ForegroundColorSpan
import android.widget.TextView
import com.gprayer.app.core.Prefs
import com.gprayer.app.ui.BookActivity
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

/**
 * The user's asks on the books: two page-turn buttons, one on each side, and a page that looks
 * typeset instead of raw text poured into a scroll view.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33])
class BookPageTurnTest {

    private fun openRiyad(): BookActivity {
        Prefs.init(RuntimeEnvironment.getApplication())
        // the one-time page reorder would move page 1 to wherever the corrected order puts it
        Prefs.markMigrationDone("riyad_pages_reordered_v1")
        Prefs.setBookPage(BookActivity.RIYAD, 1)
        val intent = Intent(RuntimeEnvironment.getApplication(), BookActivity::class.java)
            .putExtra(BookActivity.EXTRA_BOOK, BookActivity.RIYAD)
        return Robolectric.buildActivity(BookActivity::class.java, intent).setup().get()
    }

    @Test
    fun theTwoButtonsTurnThePage() {
        val a = openRiyad()
        val prev = a.findViewById<TextView>(R.id.book_prev_btn)
        val next = a.findViewById<TextView>(R.id.book_next_btn)
        val footer = a.findViewById<TextView>(R.id.book_footer)

        assertFalse("on the first page there is nothing before it", prev.isEnabled)
        assertTrue("the way forward is open", next.isEnabled)
        val first = footer.text.toString()

        next.performClick()
        assertEquals("the forward button moves one page on", 2, Prefs.bookPage(BookActivity.RIYAD))
        assertTrue("the page number follows", footer.text.toString() != first)
        assertTrue("now there is a page behind", prev.isEnabled)

        prev.performClick()
        assertEquals("and the back button returns", 1, Prefs.bookPage(BookActivity.RIYAD))
    }

    @Test
    fun thePageIsTypesetNotRaw() {
        val a = openRiyad()
        val body = a.findViewById<TextView>(R.id.book_body)
        val text = body.text
        assertTrue("the page is a styled span, not a plain string", text is Spanned)
        val spans = (text as Spanned).getSpans(0, text.length, ForegroundColorSpan::class.java)
        assertTrue("the book's own marks carry a colour", spans.isNotEmpty())
        assertTrue("the page has paragraph air", text.toString().contains("\n\n"))
    }
}
