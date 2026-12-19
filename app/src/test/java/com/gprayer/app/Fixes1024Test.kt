package com.gprayer.app

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.os.Looper
import android.view.View
import android.view.ViewGroup
import android.widget.TextView
import androidx.test.core.app.ApplicationProvider
import com.gprayer.app.core.AdhanSound
import com.gprayer.app.core.Prefs
import com.gprayer.app.core.ReadingHistory
import com.gprayer.app.ui.LibraryActivity
import com.gprayer.app.ui.QuranReaderActivity
import com.gprayer.app.ui.SettingsActivity
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.FileOutputStream

/** The books grid, the mark that saves itself, and the adhan file name in settings. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33], qualifiers = "ar-rEG-w411dp-h891dp-xxhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class Fixes1024Test {

    private fun shot(root: View, name: String, height: Int = 1900) {
        root.measure(
            View.MeasureSpec.makeMeasureSpec(1080, View.MeasureSpec.EXACTLY),
            View.MeasureSpec.makeMeasureSpec(height, View.MeasureSpec.EXACTLY)
        )
        root.layout(0, 0, 1080, height)
        val bitmap = Bitmap.createBitmap(1080, height, Bitmap.Config.ARGB_8888)
        root.draw(Canvas(bitmap))
        FileOutputStream("/tmp/shot-$name.png").use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
    }

    private fun views(root: View, out: MutableList<View> = ArrayList()): List<View> {
        out.add(root)
        if (root is ViewGroup) for (i in 0 until root.childCount) views(root.getChildAt(i), out)
        return out
    }

    private fun texts(root: View): List<String> =
        views(root).filterIsInstance<TextView>().map { it.text?.toString().orEmpty() }

    @Test
    fun theBooksAreRowsOnTheBooksPage() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        Prefs.init(context)
        val controller = Robolectric.buildActivity(LibraryActivity::class.java).setup()
        shadowOf(Looper.getMainLooper()).idle()
        val activity = controller.get()
        val root: View = activity.window.decorView
        shot(root, "library-home")

        // HOME is the grid of square cards; the hadith card is the door to the books.
        val hadithCard = views(root).filterIsInstance<TextView>()
            .firstOrNull { it.text?.toString() == context.getString(R.string.lib_row_hadith) }
        assertTrue("the hadith card is not on the library home: " + texts(root), hadithCard != null)
        var card: View? = hadithCard!!.parent as? View
        while (card != null && !card.isClickable) card = card.parent as? View
        assertTrue("the hadith card does not open anything", card != null)
        card!!.performClick()
        shadowOf(Looper.getMainLooper()).idle()
        shot(root, "library-books")

        val names = listOf("صحيح البخاري", "صحيح مسلم", "سنن أبي داود", "سنن الترمذي", "سنن النسائي", "سنن ابن ماجه")
        val books = views(root).filterIsInstance<TextView>().filter { it.text?.toString() in names }
        assertEquals("the books are not on the books page: " + texts(root), names.size, books.size)

        val screen = (root as ViewGroup).width
        val density = context.resources.displayMetrics.density
        for (book in books) {
            val row = book.parent as View
            // A row, not a card: a full-width strip, tall enough to tap, wider than it is tall.
            assertTrue("${book.text} is not full width: ${row.width}px of $screen", row.width >= screen * 0.8f)
            assertTrue("${book.text} is still a square card: ${row.width}x${row.height}", row.width > row.height)
            assertTrue(
                "${book.text}'s row is under 56dp tall: ${row.height}px",
                row.height >= (56 * density).toInt()
            )
            assertTrue("${book.text}'s row is not tappable", row.isClickable)
            // The name and its count share the one row.
            val group = row as ViewGroup
            assertEquals("${book.text}'s row does not carry a name and a count", 2, group.childCount)
            assertTrue("the count of ${book.text} is not text", group.getChildAt(1) is TextView)
        }
        // Every book row is the same width: the list is one column, not a ragged grid.
        val widths = books.map { (it.parent as View).width }.toSet()
        assertEquals("the book rows are not one column: $widths", 1, widths.size)
    }

    @Test
    fun everyListPageUsesTheSameRowStructure() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        Prefs.init(context)
        val controller = Robolectric.buildActivity(LibraryActivity::class.java).setup()
        shadowOf(Looper.getMainLooper()).idle()
        val activity = controller.get()
        val root: View = activity.window.decorView

        fun openTheBooks() {
            val hadithCard = views(root).filterIsInstance<TextView>()
                .firstOrNull { it.text?.toString() == context.getString(R.string.lib_row_hadith) }
            var card: View? = hadithCard?.parent as? View
            while (card != null && !card.isClickable) card = card.parent as? View
            card?.performClick()
            shadowOf(Looper.getMainLooper()).idle()
        }

        // A row: a tappable horizontal strip whose first child is the 16sp name.
        fun rowsOn(): List<android.view.ViewGroup> = views(root).filterIsInstance<android.view.ViewGroup>().filter { v ->
            v is android.widget.LinearLayout &&
                v.orientation == android.widget.LinearLayout.HORIZONTAL &&
                v.isClickable && v.childCount >= 1 &&
                (v.getChildAt(0) as? TextView)?.textSize == 16f
        }

        openTheBooks()
        shot(root, "library-books-rows")
        val books = rowsOn()
        assertTrue("no rows on the books page: " + texts(root), books.size >= 7)
        // Search, the six books and the sunnah section are all the same row.
        val heights = books.map { it.minimumHeight }.toSet()
        val lefts = books.map { it.paddingLeft }.toSet()
        val firstText = books.map { (it.getChildAt(0) as TextView).textSize }.toSet()
        assertEquals("the books page rows differ in height: $heights", 1, heights.size)
        assertEquals("the books page rows differ in padding: $lefts", 1, lefts.size)
        assertEquals("the books page rows differ in title size: $firstText", 1, firstText.size)

        // A chapter page uses the same row, so every list in the library reads the same.
        val bukhari = books.first { (it.getChildAt(0) as TextView).text?.toString() == "صحيح البخاري" }
        bukhari.performClick()
        shadowOf(Looper.getMainLooper()).idle()
        shot(root, "library-chapters-rows")
        val chapters = rowsOn()
        assertTrue("no rows on the chapters page: " + texts(root), chapters.size >= 5)
        assertEquals("the chapters page rows differ in height", heights, chapters.map { it.minimumHeight }.toSet())
        assertEquals("the chapters page rows differ in padding", lefts, chapters.map { it.paddingLeft }.toSet())
        assertEquals(
            "the chapters page rows differ in title size",
            firstText, chapters.map { (it.getChildAt(0) as TextView).textSize }.toSet()
        )
        val screen = (root as ViewGroup).width
        for (row in chapters) {
            assertTrue("a chapter row is not full width: ${row.width}px of $screen", row.width >= screen * 0.8f)
            assertTrue("a chapter row is not tappable", row.isClickable)
        }
    }

    @Test
    fun theReaderMarksItsOwnPlace() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        Prefs.init(context)
        Prefs.continuePage = 0
        Prefs.quranLastPage = 12
        val startedAt = System.currentTimeMillis()
        val intent = android.content.Intent(context, QuranReaderActivity::class.java)
            .putExtra(QuranReaderActivity.EXTRA_PAGE, 12)
        val controller = Robolectric.buildActivity(QuranReaderActivity::class.java, intent).setup()
        shadowOf(Looper.getMainLooper()).idle()
        val reader = controller.get()
        shot(reader.window.decorView, "probe-mark")

        controller.pause()
        shadowOf(Looper.getMainLooper()).idle()

        val page = Prefs.quranLastPage
        assertTrue("no page was recorded", page in 1..604)
        assertEquals("the mark does not follow the page", page, Prefs.continuePage)
        // SPEC: reader v19 — the reader remembers the place, but the marks list belongs to
        // the reader's own bookmarks, so turning pages never plants one.
        val marks = ReadingHistory.marks(context)
        assertTrue("a page turn planted a bookmark", marks.none { it.page == page && it.time > startedAt })
    }

    @Test
    fun theAdhanRowShowsTheChosenFileName() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        Prefs.init(context)
        Prefs.adhanSound = AdhanSound.DeviceFile("content://media/external/audio/media/4321")
        Prefs.adhanDeviceName = "adhan_from_phone.mp3"
        val controller = Robolectric.buildActivity(SettingsActivity::class.java).setup()
        shadowOf(Looper.getMainLooper()).idle()
        val activity = controller.get()
        shot(activity.window.decorView, "settings-adhan-name")

        val all = texts(activity.window.decorView)
        // SPEC: the user's decision (20 Dec) - a file name reads exactly as it does on the phone.
        assertTrue("the row does not show the file name: $all", all.any { it.contains("adhan_from_phone.mp3") })
        assertTrue(
            "the file name was digit-converted on the screen: $all",
            all.none { it.contains(com.gprayer.app.core.Digits.of("adhan_from_phone.mp3")) }
        )
    }

    @Test
    fun anOldChoiceWithoutANameStillShowsOne() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        Prefs.init(context)
        Prefs.adhanSound = AdhanSound.DeviceFile("content://media/external/audio/media/fajr_adhan.mp3")
        Prefs.adhanDeviceName = ""
        val controller = Robolectric.buildActivity(SettingsActivity::class.java).setup()
        shadowOf(Looper.getMainLooper()).idle()
        val activity = controller.get()

        assertEquals("the name was not recovered from the stored uri", "fajr_adhan.mp3", Prefs.adhanDeviceName)
        val all = texts(activity.window.decorView)
        assertTrue("the row still shows the placeholder: $all", all.any { it.contains("fajr_adhan.mp3") })
        assertTrue(
            "the recovered name was digit-converted on the screen: $all",
            all.none { it.contains(com.gprayer.app.core.Digits.of("fajr_adhan.mp3")) }
        )
    }
}
