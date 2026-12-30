package com.gprayer.app

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.os.Looper
import android.view.View
import androidx.test.core.app.ApplicationProvider
import com.gprayer.app.core.AppTheme
import com.gprayer.app.core.Prefs
import com.gprayer.app.ui.DownloadsActivity
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.FileOutputStream

/** The recitations section of the one downloads screen: the reader, the state, the three levels. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33], qualifiers = "ar-rEG-w360dp-h720dp-hdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class HubAudioShotTest {

    private fun firstScroll(view: View): android.widget.ScrollView? {
        if (view is android.widget.ScrollView) return view
        if (view is android.view.ViewGroup) {
            for (i in 0 until view.childCount) firstScroll(view.getChildAt(i))?.let { return it }
        }
        return null
    }

    @Test
    fun theRecitationsSection() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        Prefs.init(context)
        Prefs.language = "ar"
        Prefs.theme = AppTheme.WHITE
        val activity = Robolectric.buildActivity(DownloadsActivity::class.java).setup().get()
        shadowOf(Looper.getMainLooper()).idle()
        val content = activity.window.decorView.findViewById<View>(android.R.id.content) as android.view.ViewGroup
        val root = content.getChildAt(0) as android.view.ViewGroup
        root.measure(
            View.MeasureSpec.makeMeasureSpec(540, View.MeasureSpec.EXACTLY),
            View.MeasureSpec.makeMeasureSpec(1080, View.MeasureSpec.EXACTLY)
        )
        root.layout(0, 0, 540, 1080)
        val scroll = firstScroll(root) ?: return
        shadowOf(Looper.getMainLooper()).idle()
        scroll.scrollTo(0, 2760)
        shadowOf(Looper.getMainLooper()).idle()
        val bitmap = Bitmap.createBitmap(540, 1080, Bitmap.Config.ARGB_8888)
        root.draw(Canvas(bitmap))
        FileOutputStream(TestShots.path("hub-audio.png")).use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
        bitmap.recycle()
    }
}
