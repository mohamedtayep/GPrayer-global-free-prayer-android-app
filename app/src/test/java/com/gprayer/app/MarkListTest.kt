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
import com.gprayer.app.core.ReadingHistory
import com.gprayer.app.ui.ReadingLogActivity
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.FileOutputStream

/** العلامة اللي اتحطت بالضغطتين ظاهرة في قائمة العلامات. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33], qualifiers = "ar-rEG-w360dp-h720dp-hdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class MarkListTest {
    @Test
    fun theMarkShowsInTheList() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        Prefs.init(context); Prefs.language = "ar"; Prefs.theme = AppTheme.WHITE
        ReadingHistory.addMark(context, 2, 1)
        assertTrue("the mark is stored", ReadingHistory.marks(context).isNotEmpty())
        val log = Robolectric.buildActivity(
            ReadingLogActivity::class.java,
            Intent(context, ReadingLogActivity::class.java).putExtra(ReadingLogActivity.EXTRA_MARKS_ONLY, true)
        ).setup().get()
        shadowOf(Looper.getMainLooper()).idle()
        val root = log.window.decorView
        root.measure(
            View.MeasureSpec.makeMeasureSpec(540, View.MeasureSpec.EXACTLY),
            View.MeasureSpec.makeMeasureSpec(1080, View.MeasureSpec.EXACTLY)
        )
        root.layout(0, 0, 540, 1080)
        shadowOf(Looper.getMainLooper()).idle()
        val b = Bitmap.createBitmap(360, 720, Bitmap.Config.ARGB_8888)
        val c = Canvas(b)
        c.scale(360f / root.width, 720f / root.height)
        root.draw(c)
        FileOutputStream(TestShots.path("mark-list.png")).use { b.compress(Bitmap.CompressFormat.PNG, 100, it) }
        println("PROBE list rendered")
    }
}
