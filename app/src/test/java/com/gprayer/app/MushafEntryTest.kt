package com.gprayer.app

import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Canvas
import android.os.Looper
import android.view.View
import android.widget.ListView
import android.widget.TextView
import androidx.test.core.app.ApplicationProvider
import com.gprayer.app.core.AppTheme
import com.gprayer.app.core.Prefs
import com.gprayer.app.ui.MushafReaderActivity
import com.gprayer.app.ui.QuranActivity
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File
import java.io.FileOutputStream

/**
 * What opens when the reader is chosen: the «المصحف» tab, then a page.
 *
 * This is the check the last build failed: the tab still handed the old text reader the page.
 * It now opens the printed page itself, and the shot proves what is on screen afterwards.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33], qualifiers = "ar-rEG-w360dp-h720dp-hdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class MushafEntryTest {

    @Test
    fun theQuranTabOpensThePrintedPage() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        Prefs.init(context)
        Prefs.language = "ar"
        Prefs.theme = AppTheme.WHITE

        val quran = Robolectric.buildActivity(QuranActivity::class.java).setup().get()
        quran.findViewById<TextView>(R.id.tabPages).performClick()
        shadowOf(Looper.getMainLooper()).idle()
        val list = quran.findViewById<ListView>(R.id.quranList)
        list.performItemClick(list, 0, list.adapter.getItemId(0))
        shadowOf(Looper.getMainLooper()).idle()

        val next: Intent = shadowOf(quran).nextStartedActivity
        val target = next.component?.className ?: ""
        println("QURAN_TAB_OPENS=" + target)
        assertEquals(MushafReaderActivity::class.java.name, target)

        val reader = Robolectric.buildActivity(MushafReaderActivity::class.java, next).setup().get()
        shadowOf(Looper.getMainLooper()).idle()
        shoot(reader.window.decorView, "entry-pages")
        reader.findViewById<View>(R.id.btnDrawer).performClick()
        shadowOf(Looper.getMainLooper()).idle()
        shoot(reader.window.decorView, "entry-pages-drawer")
    }

    private fun shoot(view: View, name: String) {
        val root: View = view
        root.measure(
            View.MeasureSpec.makeMeasureSpec(540, View.MeasureSpec.EXACTLY),
            View.MeasureSpec.makeMeasureSpec(1080, View.MeasureSpec.EXACTLY)
        )
        root.layout(0, 0, 540, 1080)
        shadowOf(Looper.getMainLooper()).idle()
        val bitmap = Bitmap.createBitmap(540, 1080, Bitmap.Config.ARGB_8888)
        root.draw(Canvas(bitmap))
        File("/downloads").mkdirs()
        FileOutputStream(TestShots.path("$name.png")).use {
            bitmap.compress(Bitmap.CompressFormat.PNG, 100, it)
        }
        bitmap.recycle()
    }
}
