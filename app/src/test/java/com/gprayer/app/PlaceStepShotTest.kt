package com.gprayer.app

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.os.Looper
import android.view.View
import android.widget.TextView
import androidx.test.core.app.ApplicationProvider
import com.gprayer.app.core.Prefs
import com.gprayer.app.ui.FirstRunActivity
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File
import java.io.FileOutputStream

/** خطوة «مكانك» في أول تشغيل: إيه اللي على الشاشة بالظبط، وفيه ولا مفيش أحمر/فاضي. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33], qualifiers = "ar-rEG-w360dp-h780dp-xxhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class PlaceStepShotTest {

    private val context: Context get() = ApplicationProvider.getApplicationContext()

    @Test
    fun placeStep() {
        com.gprayer.app.core.Fonts.renderOverride = true
        Prefs.init(context)
        Prefs.onboarded = false
        Prefs.city = ""
        val a = Robolectric.buildActivity(FirstRunActivity::class.java).setup().get()
        val root = a.window.decorView
        fun layout() {
            root.measure(
                View.MeasureSpec.makeMeasureSpec(1080, View.MeasureSpec.EXACTLY),
                View.MeasureSpec.makeMeasureSpec(2340, View.MeasureSpec.EXACTLY)
            )
            root.layout(0, 0, 1080, 2340)
            shadowOf(Looper.getMainLooper()).idle()
        }
        layout()
        a.tickForTest()   // language -> place
        shadowOf(Looper.getMainLooper()).idle()
        layout()
        println("PLACE step=" + a.stepForTest())
        val texts = ArrayList<String>()
        fun walk(v: View) {
            if (v is TextView) texts.add("[" + (v.text?.length ?: 0) + "]" + (v.text?.toString() ?: ""))
            if (v is android.view.ViewGroup) for (i in 0 until v.childCount) walk(v.getChildAt(i))
        }
        walk(root)
        texts.forEach { println("PLACE text $it") }
        val bmp = Bitmap.createBitmap(1080, 2340, Bitmap.Config.ARGB_8888)
        root.draw(Canvas(bmp))
        File("/tmp/shots").mkdirs()
        FileOutputStream("/tmp/shots/place-step.png").use { bmp.compress(Bitmap.CompressFormat.PNG, 100, it) }
        bmp.recycle()
        println("PLACE shot saved")
    }
}
