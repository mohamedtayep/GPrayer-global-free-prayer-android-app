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
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.FileOutputStream

/** جولة بصرية: كل شاشة على نفس المقاس، عشان نقارن الهوية. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33], qualifiers = "ar-rEG-w360dp-h720dp-hdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class VisualSweepTest {

    private fun shot(view: View, name: String) {
        val b = Bitmap.createBitmap(360, 720, Bitmap.Config.ARGB_8888)
        val c = Canvas(b)
        c.scale(360f / view.width, 720f / view.height)
        view.draw(c)
        FileOutputStream("/downloads/sweep-$name.png").use { b.compress(Bitmap.CompressFormat.PNG, 100, it) }
        b.recycle()
    }

    private fun open(cls: Class<*>, name: String, extra: Intent.() -> Unit = {}) {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val intent = Intent(context, cls).apply { extra() }
        val a = Robolectric.buildActivity(cls as Class<android.app.Activity>, intent).setup().get()
        shadowOf(Looper.getMainLooper()).idle()
        val root = a.window.decorView
        root.measure(
            View.MeasureSpec.makeMeasureSpec(540, View.MeasureSpec.EXACTLY),
            View.MeasureSpec.makeMeasureSpec(1080, View.MeasureSpec.EXACTLY)
        )
        root.layout(0, 0, 540, 1080)
        shadowOf(Looper.getMainLooper()).idle()
        shot(root, name)
        a.finish()
        shadowOf(Looper.getMainLooper()).idle()
    }

    @Test
    fun theMainScreens() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        Prefs.init(context); Prefs.language = "ar"; Prefs.theme = AppTheme.WHITE
        open(com.gprayer.app.ui.MainActivity::class.java, "home")
        open(com.gprayer.app.ui.LibraryActivity::class.java, "library")
        open(com.gprayer.app.ui.QuranActivity::class.java, "quran")
        open(com.gprayer.app.ui.DownloadsActivity::class.java, "downloads")
        open(com.gprayer.app.ui.TasbihActivity::class.java, "tasbih")
        open(com.gprayer.app.ui.RadioActivity::class.java, "radio")
        println("PROBE sweep done")
    }
}
