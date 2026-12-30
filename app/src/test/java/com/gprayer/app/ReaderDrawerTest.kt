package com.gprayer.app

import android.app.Activity
import android.os.Looper
import android.widget.TextView
import androidx.test.core.app.ApplicationProvider
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

/**
 * دليل ملموس على كروت الدرج في القارئين: بنفتح الشاشتين، بنبني الدرج، وبنطبع
 * اسم الـActivity وعدد الكروت وأسماءها بالترتيب.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33], qualifiers = "ar-rEG-w411dp-h891dp-xxhdpi")
class ReaderDrawerTest {

    private fun idle() = shadowOf(Looper.getMainLooper()).idle()

    /**
     * عناوين صفوف الدرج كما تُرسم فعلًا.
     *
     * قبل كده كانت بتنده `tiles()` بالريفلكشن، لكن `tiles()` كانت بيلدر قديم ميت واتشال
     * (٢٩ ديسمبر) — الدرج الحقيقي بيتبني بـ`buildDrawer()` و`drawerRow(...)`. الصف =
     * حاوية قابلة للضغط فيها أيقونة وعنوان، فبنقرا العنوان منها بالترتيب.
     */
    private fun tileLabels(activity: Activity): List<String> {
        val column = activity.findViewById<android.widget.LinearLayout>(R.id.drawerColumn)
            ?: return emptyList()
        val out = ArrayList<String>()
        fun walk(view: android.view.View) {
            if (view is android.view.ViewGroup && view.isClickable) {
                val title = (0 until view.childCount)
                    .map { view.getChildAt(it) }
                    .filterIsInstance<TextView>()
                    .firstOrNull { it.visibility == android.view.View.VISIBLE }
                    ?.text?.toString()
                if (!title.isNullOrBlank() && hasImageInside(view)) out.add(title)
            }
            if (view is android.view.ViewGroup) for (i in 0 until view.childCount) walk(view.getChildAt(i))
        }
        walk(column)
        return out
    }

    private fun hasImageInside(v: android.view.View): Boolean {
        if (v is android.widget.ImageView) return true
        if (v is android.view.ViewGroup) for (i in 0 until v.childCount) if (hasImageInside(v.getChildAt(i))) return true
        return false
    }

    private fun buildDrawer(activity: Activity) {
        val method = activity.javaClass.getDeclaredMethod("buildDrawer")
        method.isAccessible = true
        method.invoke(activity)
        idle()
    }

    /** نصوص العناوين اللي بتظهر فعلًا جوه عمود الدرج. */
    private fun drawerTexts(activity: Activity): List<String> {
        val column = activity.findViewById<android.widget.LinearLayout>(R.id.drawerColumn) ?: return emptyList()
        val out = ArrayList<String>()
        fun walk(view: android.view.View) {
            if (view is TextView && view.visibility == android.view.View.VISIBLE) {
                val text = view.text?.toString().orEmpty()
                if (text.isNotBlank()) out.add(text)
            }
            if (view is android.view.ViewGroup) {
                for (i in 0 until view.childCount) walk(view.getChildAt(i))
            }
        }
        walk(column)
        return out
    }

    @Test
    fun textReaderDrawerTiles() {
        val controller = Robolectric.buildActivity(
            com.gprayer.app.ui.QuranReaderActivity::class.java
        ).setup()
        idle()
        val activity = controller.get()
        buildDrawer(activity)
        val labels = tileLabels(activity)
        println("ACTIVITY(text) = " + activity.javaClass.name)
        println("TEXT tiles = " + labels.size + " -> " + labels.joinToString(" · "))
        println("TEXT drawer texts = " + drawerTexts(activity).joinToString(" | "))
        // 2.0.7: النصي بقى عنده نفس السبعة (القارئ والتمرير اتضافوا)
        assertEquals("عدد كروت درج القارئ النصي", 7, labels.size)
    }

    @Test
    fun imageReaderDrawerTiles() {
        val intent = android.content.Intent(
            ApplicationProvider.getApplicationContext(),
            com.gprayer.app.ui.MushafReaderActivity::class.java
        ).putExtra(com.gprayer.app.ui.MushafReaderActivity.EXTRA_PAGE, 1)
        val controller = Robolectric.buildActivity(
            com.gprayer.app.ui.MushafReaderActivity::class.java, intent
        ).setup()
        idle()
        val activity = controller.get()
        buildDrawer(activity)
        val labels = tileLabels(activity)
        println("ACTIVITY(image) = " + activity.javaClass.name)
        println("IMAGE tiles = " + labels.size + " -> " + labels.joinToString(" · "))
        println("IMAGE drawer texts = " + drawerTexts(activity).joinToString(" | "))
        assertEquals("عدد كروت درج المصحف المصوّر", 7, labels.size)
    }

    /** الاختبار اللي يهم محمد: نفس الكروت بنفس الترتيب في المصحفين. */
    @Test
    fun bothDrawersCarryTheSameTilesInTheSameOrder() {
        val text = Robolectric.buildActivity(com.gprayer.app.ui.QuranReaderActivity::class.java).setup()
        idle()
        val textLabels = tileLabels(text.get())

        val intent = android.content.Intent(
            ApplicationProvider.getApplicationContext(),
            com.gprayer.app.ui.MushafReaderActivity::class.java
        ).putExtra(com.gprayer.app.ui.MushafReaderActivity.EXTRA_PAGE, 1)
        val image = Robolectric.buildActivity(
            com.gprayer.app.ui.MushafReaderActivity::class.java, intent
        ).setup()
        idle()
        val imageLabels = tileLabels(image.get())

        println("TEXT  = " + textLabels.joinToString(" · "))
        println("IMAGE = " + imageLabels.joinToString(" · "))
        assertEquals("نفس الكروت بنفس الترتيب", imageLabels, textLabels)
    }
}
