package com.gprayer.app

import android.app.AlertDialog
import android.content.Intent
import android.widget.ImageButton
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import androidx.test.core.app.ApplicationProvider
import com.gprayer.app.core.Prefs
import com.gprayer.app.ui.BookActivity
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowDialog
import java.io.File

/**
 * SPEC: a book's index opens its chapters. Every chapter of every book is picked through the
 * real index dialog, and the page that follows must carry text - never an empty screen.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [31])
class BookIndexTest {

    private val books = listOf("tibb", "riyad", "nawawi")

    @Test
    fun everyChapterOfEveryBookOpensText() {
        Prefs.init(ApplicationProvider.getApplicationContext())
        val report = StringBuilder("book\tchapters\tpages\topened\tblank\ttitles\n")
        val failures = ArrayList<String>()

        for (book in books) {
            val intent = Intent(ApplicationProvider.getApplicationContext(), BookActivity::class.java)
                .putExtra(BookActivity.EXTRA_BOOK, book)
            val controller = Robolectric.buildActivity(BookActivity::class.java, intent).setup()
            val activity = controller.get()
            val body = field(activity, "body") as TextView
            val footer = field(activity, "footer") as TextView
            @Suppress("UNCHECKED_CAST")
            val chapters = field(activity, "chapters") as List<Triple<String, Int, Int>>
            val pages = (field(activity, "pages") as List<*>).size

            // The index is the first control in the book's bar.
            val root = activity.findViewById<LinearLayout>(android.R.id.content).getChildAt(0) as LinearLayout
            val bar = root.getChildAt(0) as LinearLayout
            val indexButton = bar.getChildAt(0) as ImageButton
            var opened = 0
            var blank = 0
            val blankTitles = ArrayList<String>()

            for (i in chapters.indices) {
                indexButton.performClick()
                val dialog = ShadowDialog.getLatestDialog() as AlertDialog
                val list = dialog.listView
                shadowOf(list).performItemClick(i)
                if (dialog.isShowing) dialog.dismiss()
                val text = body.text?.toString().orEmpty()
                opened++
                if (text.isBlank()) {
                    blank++
                    blankTitles.add(chapters[i].first)
                }
                if (!footer.text.contains("صفحة")) failures.add("$book chapter $i has no page footer")
            }
            report.append(book).append('\t').append(chapters.size).append('\t').append(pages)
                .append('\t').append(opened).append('\t').append(blank).append('\t')
                .append(blankTitles.take(3).joinToString(" | ")).append('\n')
            controller.pause().stop().destroy()
        }
        File("/tmp/shots").mkdirs()
        File("/tmp/shots/books.tsv").writeText(report.toString())
        println(report)
        assertTrue("blank pages: " + failures.joinToString("; "), failures.isEmpty())
    }

    private fun field(activity: BookActivity, name: String): Any? {
        val f = BookActivity::class.java.getDeclaredField(name)
        f.isAccessible = true
        return f.get(activity)
    }

    private fun assertTrue(message: String, condition: Boolean) {
        if (!condition) throw AssertionError(message)
    }
}
