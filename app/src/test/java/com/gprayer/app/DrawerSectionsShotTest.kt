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
import com.gprayer.app.ui.MushafReaderActivity
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File
import java.io.FileOutputStream

/** الدرج بالقسمين: الأدوات والقراءة (قرار محمد). */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33], qualifiers = "ar-rEG-w411dp-h891dp-xxhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class DrawerSectionsShotTest {

    private fun shot(name: String, night: Boolean) {
        val context = ApplicationProvider.getApplicationContext<Context>()
        Prefs.init(context)
        Prefs.language = "ar"
        Prefs.theme = if (night) AppTheme.DARK else AppTheme.WHITE
        val page = 10
        val dir = File(context.filesDir, "mushaf-pages").apply { mkdirs() }
        val light = File("/workspace/render-assets/page_light.png")
        val dark = File("/workspace/render-assets/page_dark.png")
        if (light.exists()) light.copyTo(File(dir, "p$page.png"), overwrite = true)
        if (dark.exists()) dark.copyTo(File(dir, "p${page}dark.png"), overwrite = true)

        val intent = Intent(context, MushafReaderActivity::class.java)
            .putExtra(MushafReaderActivity.EXTRA_PAGE, page)
        val activity = Robolectric.buildActivity(MushafReaderActivity::class.java, intent).setup().get()
        val root: View = activity.window.decorView
        val w = 1233
        val h = 2673
        root.measure(View.MeasureSpec.makeMeasureSpec(w, View.MeasureSpec.EXACTLY),
            View.MeasureSpec.makeMeasureSpec(h, View.MeasureSpec.EXACTLY))
        root.layout(0, 0, w, h)
        shadowOf(Looper.getMainLooper()).idle()
        activity.openDrawerForTest()
        shadowOf(Looper.getMainLooper()).idle()
        root.measure(View.MeasureSpec.makeMeasureSpec(w, View.MeasureSpec.EXACTLY),
            View.MeasureSpec.makeMeasureSpec(h, View.MeasureSpec.EXACTLY))
        root.layout(0, 0, w, h)
        shadowOf(Looper.getMainLooper()).idle()
        val bitmap = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        root.draw(Canvas(bitmap))
        File("/tmp/drawer").mkdirs()
        FileOutputStream("/tmp/drawer/$name.png").use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
        bitmap.recycle()
    }

    @Test fun drawerDay() = shot("drawer-day", night = false)

    @Test fun drawerNight() = shot("drawer-night", night = true)
}
