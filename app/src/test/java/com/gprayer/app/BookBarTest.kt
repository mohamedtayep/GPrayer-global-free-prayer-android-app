package com.gprayer.app

import android.content.Context
import android.content.Intent
import android.view.View
import android.view.ViewGroup
import android.widget.TextView
import androidx.test.core.app.ApplicationProvider
import com.gprayer.app.core.Prefs
import com.gprayer.app.ui.BookActivity
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * SPEC: the book's bar says what it does - an index, and two type-size buttons that really change
 * the type. Every book screen gets the same bar.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33])
class BookBarTest {

    private fun texts(view: View): List<TextView> {
        val out = ArrayList<TextView>()
        if (view is TextView) out.add(view)
        if (view is ViewGroup) for (i in 0 until view.childCount) out.addAll(texts(view.getChildAt(i)))
        return out
    }

    @Test
    fun theBarCarriesAWordForEveryButtonAndTheSizeButtonsWork() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        Prefs.init(context)
        for (book in listOf("tibb", "riyad", "nawawi")) {
            Prefs.bookTextScale = 18f
            val intent = Intent(context, BookActivity::class.java).putExtra(BookActivity.EXTRA_BOOK, book)
            val activity = Robolectric.buildActivity(BookActivity::class.java, intent).setup().get()
            val root = activity.window.decorView
            val labels = texts(root).map { it.text?.toString() ?: "" }
            println("$book bar: $labels")
            assertTrue("$book has an index button", labels.contains("فهرس"))
            assertTrue("$book has a smaller button", labels.contains("أ−"))
            assertTrue("$book has a larger button", labels.contains("أ+"))

            // the book's own page is the longest text on the screen, whatever its length
            val body = texts(root).maxByOrNull { it.text?.length ?: 0 }!!
            val before = body.textSize
            texts(root).first { it.text?.toString() == "أ+" }.performClick()
            val bigger = body.textSize
            texts(root).first { it.text?.toString() == "أ−" }.performClick()
            texts(root).first { it.text?.toString() == "أ−" }.performClick()
            val smaller = body.textSize
            println("$book sizes: $before -> $bigger -> $smaller")
            assertTrue("$book: larger really grows the type", bigger > before)
            assertTrue("$book: smaller really shrinks it", smaller < bigger)
        }
    }
}
