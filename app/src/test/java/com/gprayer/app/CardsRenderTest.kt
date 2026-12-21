package com.gprayer.app

import android.graphics.Bitmap
import android.graphics.Canvas
import android.os.Looper
import android.view.View
import androidx.test.core.app.ApplicationProvider
import com.gprayer.app.core.Prefs
import com.gprayer.app.ui.QuranActivity
import com.gprayer.app.ui.QuranReaderActivity
import com.gprayer.app.ui.ReadingLogActivity
import com.gprayer.app.ui.SettingsActivity
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.FileOutputStream

/** Renders the four screens that were restyled, so the look can be looked at. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33], qualifiers = "ar-rEG-w411dp-h891dp-xxhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class CardsRenderTest {

    private fun shoot(root: View, name: String) {
        root.measure(
            View.MeasureSpec.makeMeasureSpec(1080, View.MeasureSpec.EXACTLY),
            View.MeasureSpec.makeMeasureSpec(1900, View.MeasureSpec.EXACTLY)
        )
        root.layout(0, 0, 1080, 1900)
        shadowOf(Looper.getMainLooper()).idle()
        val bitmap = Bitmap.createBitmap(1080, 1900, Bitmap.Config.ARGB_8888)
        root.draw(Canvas(bitmap))
        FileOutputStream("/tmp/cards-$name.png").use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
        bitmap.recycle()
    }

    private fun start(clazz: Class<*>): View {
        val context = ApplicationProvider.getApplicationContext<android.content.Context>()
        Prefs.init(context)
        val controller = Robolectric.buildActivity(clazz as Class<android.app.Activity>).setup()
        shadowOf(Looper.getMainLooper()).idle()
        return controller.get().window.decorView
    }

    @Test
    fun settingsCards() = shoot(start(SettingsActivity::class.java), "settings")

    @Test
    fun indexCards() = shoot(start(QuranActivity::class.java), "index")

    @Test
    fun logCards() = shoot(start(ReadingLogActivity::class.java), "log")

    @Test
    fun readerSheetList() {
        val context = ApplicationProvider.getApplicationContext<android.content.Context>()
        Prefs.init(context)
        val intent = android.content.Intent(context, QuranReaderActivity::class.java)
            .putExtra(QuranReaderActivity.EXTRA_PAGE, 1)
        val controller = Robolectric.buildActivity(QuranReaderActivity::class.java, intent).setup()
        shadowOf(Looper.getMainLooper()).idle()
        val activity = controller.get()
        activity.openSheet(com.gprayer.app.ui.ReaderSheet.TAB_SETTINGS)
        shadowOf(Looper.getMainLooper()).idle()
        shoot(activity.window.decorView, "sheet")
    }
}
