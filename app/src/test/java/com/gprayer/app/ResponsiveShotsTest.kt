package com.gprayer.app

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.os.Looper
import android.view.View
import androidx.test.core.app.ApplicationProvider
import com.gprayer.app.core.Prefs
import com.gprayer.app.ui.LibraryActivity
import com.gprayer.app.ui.QuranIndexActivity
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.FileOutputStream

/**
 * The same two screens on three phone widths. Everything on them is measured in dp and drawn
 * against the screen the phone reports, so the picture is a check that nothing overflows, clips
 * or runs under the system bars at a size the designer never opened.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33])
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class ResponsiveShotsTest {

    private fun context(): Context = ApplicationProvider.getApplicationContext()

    private fun shoot(name: String, clazz: Class<out android.app.Activity>) {
        Prefs.init(context())
        Prefs.language = "ar"
        val controller = Robolectric.buildActivity(clazz).setup()
        shadowOf(Looper.getMainLooper()).idle()
        val metrics = context().resources.displayMetrics
        val width = metrics.widthPixels
        val height = metrics.heightPixels
        val root: View = controller.get().window.decorView
        root.measure(
            View.MeasureSpec.makeMeasureSpec(width, View.MeasureSpec.EXACTLY),
            View.MeasureSpec.makeMeasureSpec(height, View.MeasureSpec.EXACTLY)
        )
        root.layout(0, 0, width, height)
        shadowOf(Looper.getMainLooper()).idle()
        val bitmap = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
        root.draw(Canvas(bitmap))
        FileOutputStream("/tmp/$name.png").use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
    }

    @Test
    @Config(qualifiers = "ar-rEG-w360dp-h633dp-xxhdpi")
    fun index360() = shoot("size-index-360", QuranIndexActivity::class.java)

    @Test
    @Config(qualifiers = "ar-rEG-w411dp-h723dp-xxhdpi")
    fun index411() = shoot("size-index-411", QuranIndexActivity::class.java)

    @Test
    @Config(qualifiers = "ar-rEG-w480dp-h844dp-xxhdpi")
    fun index480() = shoot("size-index-480", QuranIndexActivity::class.java)

    @Test
    @Config(qualifiers = "ar-rEG-w360dp-h633dp-xxhdpi")
    fun library360() = shoot("size-library-360", LibraryActivity::class.java)

    @Test
    @Config(qualifiers = "ar-rEG-w411dp-h723dp-xxhdpi")
    fun library411() = shoot("size-library-411", LibraryActivity::class.java)

    @Test
    @Config(qualifiers = "ar-rEG-w480dp-h844dp-xxhdpi")
    fun library480() = shoot("size-library-480", LibraryActivity::class.java)
}
