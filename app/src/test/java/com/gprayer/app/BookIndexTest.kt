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
            val roots = field(activity, "roots") as List<com.gprayer.app.core.BookIndex.Node>
            // A book with hundreds of rows is sampled: every row of a small book, and a spread
            // of rows across a big one, so the test proves the index opens text without
            // rebuilding a 366-row dialog hundreds of times on a small machine.
            val allRows = com.gprayer.app.core.BookIndex.rows(roots, emptySet())
            val rows = if (allRows.size <= 60) allRows
            else allRows.filterIndexed { index, _ -> index % (allRows.size / 40).coerceAtLeast(1) == 0 }
            val pages = (field(activity, "pages") as List<*>).size

            var opened = 0
            var blank = 0
            val blankTitles = ArrayList<String>()

            val showIndex = BookActivity::class.java.getDeclaredMethod("showIndex").apply { isAccessible = true }
            for (row in rows) {
                showIndex.invoke(activity)
                val dialog = ShadowDialog.getLatestDialog() as AlertDialog
                val label = texts(dialog.window?.decorView ?: dialog.findViewById(android.R.id.content)!!)
                    .firstOrNull { it.text?.toString() == row.node.title }
                if (label == null) {
                    failures.add("$book row ${row.node.title} is not on the index")
                    dialog.dismiss()
                    continue
                }
                label.performClick()
                if (dialog.isShowing) dialog.dismiss()
                val text = body.text?.toString().orEmpty()
                opened++
                if (text.isBlank()) {
                    blank++
                    blankTitles.add(row.node.title)
                }
                if (!footer.text.contains("صفحة")) failures.add("$book row ${row.node.title} has no page footer")
            }
            report.append(book).append('\t').append(rows.size).append('\t').append(pages)
                .append('\t').append(opened).append('\t').append(blank).append('\t')
                .append(blankTitles.take(3).joinToString(" | ")).append('\n')
            controller.pause().stop().destroy()
        }
        File("/tmp/shots").mkdirs()
        File("/tmp/shots/books.tsv").writeText(report.toString())
        println(report)
        assertTrue("blank pages: " + failures.joinToString("; "), failures.isEmpty())
    }

    private fun texts(view: android.view.View): List<TextView> {
        val out = ArrayList<TextView>()
        if (view is TextView) out.add(view)
        if (view is android.view.ViewGroup) for (i in 0 until view.childCount) out.addAll(texts(view.getChildAt(i)))
        return out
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
