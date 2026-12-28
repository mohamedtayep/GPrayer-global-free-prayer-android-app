package com.gprayer.app

import android.content.Context
import android.os.Looper
import android.view.View
import android.view.ViewGroup
import android.widget.TextView
import androidx.test.core.app.ApplicationProvider
import com.gprayer.app.core.Prefs
import com.gprayer.app.ui.MushafReaderActivity
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import org.robolectric.shadows.ShadowDialog

/** كل أيقونة في بالونة وضع الصور: نفس وظايف الوضع النصي ولا لأ. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33], qualifiers = "ar-rEG-w360dp-h780dp-xxhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class MushafIconsTest {

    private val context: Context get() = ApplicationProvider.getApplicationContext()

    private fun longTexts(v: View, out: MutableList<Int>) {
        if (v is TextView) out.add(v.text?.length ?: 0)
        if (v is ViewGroup) for (i in 0 until v.childCount) longTexts(v.getChildAt(i), out)
    }

    @Test
    fun everyIconInImageReader() {
        com.gprayer.app.core.Fonts.renderOverride = true
        Prefs.init(context); Prefs.onboarded = true; Prefs.mushafTextMode = false; Prefs.nightTheme = false
        val intent = android.content.Intent(context, MushafReaderActivity::class.java)
        val a = Robolectric.buildActivity(MushafReaderActivity::class.java, intent).setup().get()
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
        // آية موجودة في صفحة معروفة: ٢:٢٥٥
        a.balloonForTest(2, 255)
        shadowOf(Looper.getMainLooper()).idle()
        val b = a.balloonInstanceForTest() ?: throw AssertionError("no balloon in the image reader")
        // الأخف: الأقسام الخمسة بس (تفسير · معاني · سبب النزول · إعراب · بلاغة) — من غير
        // إعادة قياس بين كل دوسة، لأن الجهاز ٢ جيجا والاختبار التقيل بيوقّع الـdaemon.
        for ((idx, name) in listOf(
            4 to "تفسير", 0 to "معاني الكلمات", 9 to "سبب النزول", 8 to "إعراب", 7 to "بلاغة"
        )) {
            val err = runCatching { b.tapForTest(idx) }.exceptionOrNull()
                ?.let { it.javaClass.simpleName + ":" + (it.message ?: "") }
            shadowOf(Looper.getMainLooper()).idle()
            val lens = ArrayList<Int>(); longTexts(b.container, lens)
            val shown = lens.filter { it > 40 }
            println("MICON " + idx + " [" + name + "] err=" + (err ?: "-") +
                " long=" + shown.joinToString(",") +
                " cardVisible=" + (b.container.visibility == View.VISIBLE))
        }
    }
}
