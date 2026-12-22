package com.gprayer.app

import android.app.Activity
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Canvas
import android.os.Looper
import android.view.View
import androidx.test.core.app.ApplicationProvider
import com.gprayer.app.core.AppTheme
import com.gprayer.app.core.CalcMethod
import com.gprayer.app.core.Prefs
import com.gprayer.app.core.QuranPages
import com.gprayer.app.ui.QuranReaderActivity
import com.gprayer.app.ui.ReaderSheet
import com.gprayer.app.ui.TafsirSheet
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File
import java.io.FileOutputStream

/** The sheets with no scrim under them, for the post image. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33], qualifiers = "ar-rEG-w411dp-h891dp-xxhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class SheetNoDimShotTest {

    private val width = 1080
    private val height = 2400

    private fun prepare(): Context {
        val context = ApplicationProvider.getApplicationContext<Context>()
        Prefs.init(context)
        Prefs.city = "القاهرة"
        Prefs.cityManual = true
        Prefs.hasLocation = false
        Prefs.lat = 30.0444
        Prefs.lon = 31.2357
        Prefs.method = CalcMethod.EGYPTIAN
        Prefs.methodPickedByHand = true
        Prefs.theme = AppTheme.WHITE
        Prefs.language = "ar"
        return context
    }


    /** Clears every translucent black layer in the tree: the scrims, not the content. */
    private fun clearDim(view: View) {
        val bg = view.background
        if (bg is android.graphics.drawable.ColorDrawable) {
            val color = bg.color
            val alpha = (color ushr 24) and 0xFF
            if (alpha in 1..0xF0 && ((color and 0x00FFFFFF) == 0)) view.background = null
        }
        if (view is android.view.ViewGroup) {
            for (i in 0 until view.childCount) clearDim(view.getChildAt(i))
        }
    }

    private fun shot(activity: Activity, name: String) {
        shadowOf(Looper.getMainLooper()).idle()
        val root: View = activity.window.decorView
        root.measure(
            View.MeasureSpec.makeMeasureSpec(width, View.MeasureSpec.EXACTLY),
            View.MeasureSpec.makeMeasureSpec(height, View.MeasureSpec.EXACTLY)
        )
        root.layout(0, 0, width, height)
        val bitmap = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
        root.draw(Canvas(bitmap))
        File("/tmp/post").mkdirs()
        FileOutputStream("/tmp/post/$name.png").use {
            bitmap.compress(Bitmap.CompressFormat.PNG, 100, it)
        }
    }

    private fun reader(): QuranReaderActivity {
        val context = prepare()
        val intent = Intent(context, QuranReaderActivity::class.java)
            .putExtra(QuranReaderActivity.EXTRA_SURAH, 2)
            .putExtra(QuranReaderActivity.EXTRA_AYAH, 1)
            .putExtra(QuranReaderActivity.EXTRA_PAGE, QuranPages.pageOf(context, 2, 1))
        return Robolectric.buildActivity(QuranReaderActivity::class.java, intent).setup().get()
    }

    @Test
    fun ayahSheetWithoutDim() {
        val activity = reader()
        activity.showAyah(2, 1, TafsirSheet.TAB_MENU)
        shadowOf(Looper.getMainLooper()).idle()
        activity.findViewById<View?>(R.id.sheetScrim)?.visibility = View.GONE
        clearDim(activity.window.decorView)
        shot(activity, "11-ayah-sheet")
    }

    @Test
    fun readerSheetWithoutDim() {
        val activity = reader()
        activity.openSheet(ReaderSheet.TAB_TAJWEED)
        shadowOf(Looper.getMainLooper()).idle()
        activity.findViewById<View?>(R.id.sheetScrim)?.visibility = View.GONE
        activity.sheetViewForTest()?.translationY = 0f
        shot(activity, "12-tajweed-nodim")
    }
}
