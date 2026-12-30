package com.gprayer.app

import android.app.Activity
import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.os.Looper
import android.view.View
import androidx.test.core.app.ApplicationProvider
import com.gprayer.app.core.AdhkarSets
import com.gprayer.app.core.AppTheme
import com.gprayer.app.core.Prefs
import com.gprayer.app.ui.TasbihActivity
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

/** The tasbih as it now opens: the remembrance in full, the set above it, the counter under it. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33], qualifiers = "ar-rEG-w411dp-h891dp-xxhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class TasbihGroupsShotTest {

    private val width = 1080
    private val height = 2400

    private fun prepare(theme: AppTheme): Context {
        val context = ApplicationProvider.getApplicationContext<Context>()
        Prefs.init(context)
        Prefs.theme = theme
        Prefs.language = "ar"
        Prefs.tasbihGroup = 1
        Prefs.tasbihIndex = 0
        Prefs.tasbihBead = 0
        Prefs.tasbihDoneDate = ""
        return context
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
        File("/tmp/tasbih2").mkdirs()
        FileOutputStream("/tmp/tasbih2/$name.png").use {
            bitmap.compress(Bitmap.CompressFormat.PNG, 100, it)
        }
    }

    @Test
    fun theSetsHoldTheRightCounts() {
        val context = prepare(AppTheme.WHITE)
        // البيانات هي المرجع: فصل ٢٧ فيه ٢٤ ذكر للصباح والمساء مع بعض.
        assertEquals(24, AdhkarSets.morning(context).size)
        // المساء = المشتركة + اللي فيها «أمسينا» = ٢١ (التلاتة الصباحية بس مستبعدة)
        assertEquals(21, AdhkarSets.evening(context).size)
        assertEquals(13, AdhkarSets.sleep(context).size)
        // بعد الصلاة (٨) المجموعة الرابعة: ٢٤+٢١+١٣+٨ = ٦٦
        assertEquals(8, AdhkarSets.afterPrayer(context).size)
        assertEquals(66, AdhkarSets.all(context).size)
    }

    @Test
    fun morningInTheLight() {
        prepare(AppTheme.WHITE)
        shot(Robolectric.buildActivity(TasbihActivity::class.java).setup().get(), "tasbih-morning-light")
    }

    @Test
    fun sleepInTheDark() {
        prepare(AppTheme.DARK)
        Prefs.tasbihGroup = 2
        Prefs.tasbihIndex = 0
        shot(Robolectric.buildActivity(TasbihActivity::class.java).setup().get(), "tasbih-sleep-dark")
    }
}
