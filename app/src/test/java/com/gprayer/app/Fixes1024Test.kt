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
    fun theBooksAreSmallSquaresInAGrid() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        Prefs.init(context)
        val controller = Robolectric.buildActivity(LibraryActivity::class.java).setup()
        shadowOf(Looper.getMainLooper()).idle()
        val activity = controller.get()
        shot(activity.window.decorView, "library-grid")

        val names = listOf("صحيح البخاري", "صحيح مسلم", "سنن أبي داود", "سنن الترمذي", "سنن النسائي", "سنن ابن ماجه")
        val found = views(activity.window.decorView).filterIsInstance<TextView>()
            .filter { it.text?.toString() in names }
        assertTrue("the books are not on the screen: " + texts(activity.window.decorView), found.size >= 5)
        // A square in a three-column grid: about a third of the width, and as tall as wide.
        for (card in found) {
            assertTrue("a book is still a wide strip: ${card.width}px", card.width <= activity.window.decorView.width / 3)
            val square = card.parent as View
            assertEquals("the book is not a square", square.width, square.height)
        }
    }

    @Test
    fun everySectionIsTheSameGrid() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        Prefs.init(context)
        val controller = Robolectric.buildActivity(LibraryActivity::class.java).setup()
        shadowOf(Looper.getMainLooper()).idle()
        val activity = controller.get()
        val root = activity.window.decorView
        shot(root, "library-grid-top")

        fun squares(expected: List<String>): Int {
            var found = 0
            for (label in views(root).filterIsInstance<TextView>()) {
                if (label.text?.toString() !in expected) continue
                found++
                assertTrue("${label.text} is still a wide strip", label.width <= root.width / 3)
                val square = label.parent as View
                assertEquals("${label.text} is not a square", square.width, square.height)
            }
            return found
        }

        // Adhkar: the two cards on the first screen.
        assertEquals("the adhkar section is not a grid: " + texts(root),
            2, squares(listOf("صباح ومساء", "حصن المسلم")))

        // A tall render of the same screen, so the sunnah and tools sections are in evidence.
        shot(root, "library-grid-bottom", 3600)
        assertTrue("the sunnah and tools sections are not a grid: " + texts(root),
            squares(listOf("النوافل", "المسبحة", "القبلة", "الزكاة", "القرآن")) >= 4)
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
        assertTrue("the row does not show the file name: $all", all.any { it.contains("adhan_from_phone.mp3") })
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
    }
}
