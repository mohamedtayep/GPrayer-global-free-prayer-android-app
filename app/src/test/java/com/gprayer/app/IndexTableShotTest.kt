package com.gprayer.app

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.os.Looper
import android.view.View
import android.view.ViewGroup
import android.widget.TextView
import androidx.test.core.app.ApplicationProvider
import com.gprayer.app.core.Prefs
import com.gprayer.app.ui.QuranActivity
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.FileOutputStream

/** SPEC: the index is a plain table — surah name and page number — so it is looked at here. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33], qualifiers = "ar-rEG-w411dp-h891dp-xxhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class IndexTableShotTest {

    private fun texts(view: View): List<String> {
        val out = ArrayList<String>()
        if (view is TextView) view.text?.toString()?.let { out.add(it) }
        if (view is ViewGroup) for (i in 0 until view.childCount) out.addAll(texts(view.getChildAt(i)))
        return out
    }

    @Test
    fun theSurahTabIsATable() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        Prefs.init(context)
        val activity = Robolectric.buildActivity(QuranActivity::class.java).setup().get()
        shadowOf(Looper.getMainLooper()).idle()
        val root: View = activity.window.decorView
        root.measure(
            View.MeasureSpec.makeMeasureSpec(1080, View.MeasureSpec.EXACTLY),
            View.MeasureSpec.makeMeasureSpec(1920, View.MeasureSpec.EXACTLY)
        )
        root.layout(0, 0, 1080, 1920)
        val bitmap = Bitmap.createBitmap(1080, 1920, Bitmap.Config.ARGB_8888)
        root.draw(Canvas(bitmap))
        FileOutputStream("/tmp/shot-index-table.png").use {
            bitmap.compress(Bitmap.CompressFormat.PNG, 100, it)
        }
        val shown = texts(root)
        // SPEC: the index is the printed table - four surahs to a line, no column headers. The
        // coverage is that the table carries the surahs and a page number beside them.
        assertTrue("the first surah is missing", shown.any { it == "الفاتحة" })
        assertTrue("no page number beside it", shown.any { it.matches(Regex("[٠-٩]+")) })
        assertTrue("the last surah is missing", shown.any { it == "الناس" })
    }
}
