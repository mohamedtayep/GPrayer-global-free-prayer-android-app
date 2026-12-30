package com.gprayer.app

import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Canvas
import android.os.Looper
import android.view.View
import androidx.test.core.app.ApplicationProvider
import com.gprayer.app.core.AppTheme
import com.gprayer.app.core.Prefs
import com.gprayer.app.ui.BookActivity
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.FileOutputStream

/** الكتب الخمسة بتفتح وبتقرا صفحاتها وفهرسها. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33], qualifiers = "ar-rEG-w360dp-h720dp-hdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class BooksTest {

    private fun open(key: String, name: String) {
        val context = ApplicationProvider.getApplicationContext<Context>()
        Prefs.init(context); Prefs.language = "ar"; Prefs.theme = AppTheme.WHITE
        val a = Robolectric.buildActivity(
            BookActivity::class.java,
            Intent(context, BookActivity::class.java).putExtra(BookActivity.EXTRA_BOOK, key)
        ).setup().get()
        shadowOf(Looper.getMainLooper()).idle()
        val root = a.window.decorView
        root.measure(
            View.MeasureSpec.makeMeasureSpec(540, View.MeasureSpec.EXACTLY),
            View.MeasureSpec.makeMeasureSpec(1080, View.MeasureSpec.EXACTLY)
        )
        root.layout(0, 0, 540, 1080)
        shadowOf(Looper.getMainLooper()).idle()
        val pagesField = a.javaClass.getDeclaredField("pages")
        pagesField.isAccessible = true
        val pages = pagesField.get(a) as List<*>
        val titleField = a.javaClass.getDeclaredField("bookTitle")
        titleField.isAccessible = true
        val title = titleField.get(a) as String
        println("PROBE book=$key title=$title pages=${pages.size}")
        assertTrue("$key loaded its pages", pages.size > 5)
        assertTrue("$key has a title", title.isNotEmpty())
        val b = Bitmap.createBitmap(360, 720, Bitmap.Config.ARGB_8888)
        val c = Canvas(b)
        c.scale(360f / root.width, 720f / root.height)
        root.draw(c)
        FileOutputStream(TestShots.path("book-$name.png")).use { b.compress(Bitmap.CompressFormat.PNG, 100, it) }
        b.recycle()
        a.finish()
        shadowOf(Looper.getMainLooper()).idle()
    }

    @Test
    fun everyNewBookOpens() {
        open(BookActivity.SEERAH, "seerah")
        open(BookActivity.QISAS, "qisas")
        open(BookActivity.SAHABA, "sahaba")
        open(BookActivity.UMMAHAT, "ummahat")
        open(BookActivity.KIDS, "kids")
    }
}
