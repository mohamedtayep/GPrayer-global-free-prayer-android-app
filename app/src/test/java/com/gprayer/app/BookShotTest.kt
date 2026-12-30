package com.gprayer.app

import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Canvas
import android.os.Looper
import android.view.View
import androidx.test.core.app.ApplicationProvider
import com.gprayer.app.core.Prefs
import com.gprayer.app.ui.BookActivity
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File
import java.io.FileOutputStream

/** The book page as it will look on a phone: the typeset page and the two page-turn buttons. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33], qualifiers = "ar-rEG-w411dp-h891dp-xxhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class BookShotTest {

    private fun render(book: String, page: Int, name: String, theme: com.gprayer.app.core.AppTheme = com.gprayer.app.core.AppTheme.DARK) {
        val context = ApplicationProvider.getApplicationContext<Context>()
        Prefs.init(context)
        Prefs.language = "ar"
        Prefs.bookTextScale = 19f
        Prefs.theme = theme
        Prefs.markMigrationDone("riyad_pages_reordered_v1")
        Prefs.setBookPage(book, page)
        val intent = Intent(context, BookActivity::class.java).putExtra(BookActivity.EXTRA_BOOK, book)
        val activity = Robolectric.buildActivity(BookActivity::class.java, intent).setup().get()
        val root: View = activity.window.decorView
        val w = 1080
        val h = 2100
        root.measure(View.MeasureSpec.makeMeasureSpec(w, View.MeasureSpec.EXACTLY), View.MeasureSpec.makeMeasureSpec(h, View.MeasureSpec.EXACTLY))
        root.layout(0, 0, w, h)
        shadowOf(Looper.getMainLooper()).idle()
        val bitmap = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        root.draw(Canvas(bitmap))
        File("/tmp/book").mkdirs()
        FileOutputStream("/tmp/book/$name.png").use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
        bitmap.recycle()
    }

    @Test
    fun theBookPage() {
        render(BookActivity.RIYAD, 120, "riyad-page")
        render(BookActivity.TIBB, 6, "tibb-page")
        render(BookActivity.RIYAD, 120, "riyad-page-day", com.gprayer.app.core.AppTheme.WHITE)
        render(BookActivity.TIBB, 6, "tibb-page-day", com.gprayer.app.core.AppTheme.WHITE)
    }
}
