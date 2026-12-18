package com.gprayer.app

import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Canvas
import android.view.View
import androidx.test.core.app.ApplicationProvider
import com.gprayer.app.core.AdhkarRepository
import com.gprayer.app.core.Prefs
import com.gprayer.app.ui.AdhkarChapterActivity
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.FileOutputStream

/** Renders the adhkar screen, so the counter beside every remembrance can be seen. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33], qualifiers = "ar-rEG-w411dp-h891dp-xxhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class AdhkarCounterShotTest {

    @Test
    fun morningAdhkar() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        Prefs.init(context)
        val intent = Intent(context, AdhkarChapterActivity::class.java)
            .putExtra(AdhkarChapterActivity.EXTRA_ID, AdhkarRepository.MORNING_EVENING)
            .putExtra(AdhkarChapterActivity.EXTRA_TITLE, "أذكار الصباح")
        val activity = Robolectric.buildActivity(AdhkarChapterActivity::class.java, intent).setup().get()
        shadowOf(android.os.Looper.getMainLooper()).idle()
        val root: View = activity.window.decorView
        root.measure(
            View.MeasureSpec.makeMeasureSpec(1080, View.MeasureSpec.EXACTLY),
            View.MeasureSpec.makeMeasureSpec(1900, View.MeasureSpec.EXACTLY)
        )
        root.layout(0, 0, 1080, 1900)
        shadowOf(android.os.Looper.getMainLooper()).idle()
        val bitmap = Bitmap.createBitmap(1080, 1900, Bitmap.Config.ARGB_8888)
        root.draw(Canvas(bitmap))
        FileOutputStream("/tmp/shot-adhkar.png").use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
    }
}
