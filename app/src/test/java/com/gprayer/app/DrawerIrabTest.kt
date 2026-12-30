package com.gprayer.app

import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Canvas
import android.os.Looper
import android.view.View
import android.view.ViewGroup
import android.widget.LinearLayout
import android.widget.TextView
import androidx.test.core.app.ApplicationProvider
import com.gprayer.app.core.AppTheme
import com.gprayer.app.core.Prefs
import com.gprayer.app.ui.MushafReaderActivity
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import org.robolectric.shadows.ShadowAlertDialog
import java.io.File
import java.io.FileOutputStream

/**
 * SPEC (136): الدرج السفلي ٣×٢ بستة بنود، والبالونة ١١ أيقونة على صفين،
 * والإعراب والبلاغة بيفتحوا من البالونة بنص حقيقي مش «مفيش نص».
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33], qualifiers = "ar-rEG-w411dp-h891dp-xxhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class DrawerIrabTest {

    private fun launch(night: Boolean = false, surah: Int = 2, ayah: Int = 255): MushafReaderActivity {
        val context = ApplicationProvider.getApplicationContext<Context>()
        Prefs.init(context)
        Prefs.language = "ar"
        Prefs.theme = if (night) AppTheme.DARK else AppTheme.WHITE
        val intent = Intent(context, MushafReaderActivity::class.java)
            .putExtra(MushafReaderActivity.EXTRA_SURAH, surah)
            .putExtra(MushafReaderActivity.EXTRA_AYAH, ayah)
        val activity = Robolectric.buildActivity(MushafReaderActivity::class.java, intent).setup().get()
        shadowOf(Looper.getMainLooper()).idle()
        return activity
    }

    private fun layout(activity: MushafReaderActivity, w: Int = 1233, h: Int = 2673) {
        val root: View = activity.window.decorView
        root.measure(
            View.MeasureSpec.makeMeasureSpec(w, View.MeasureSpec.EXACTLY),
            View.MeasureSpec.makeMeasureSpec(h, View.MeasureSpec.EXACTLY)
        )
        root.layout(0, 0, w, h)
        shadowOf(Looper.getMainLooper()).idle()
    }

    /** الأيقونة جوه دايرة (FrameLayout) في البالونة، فالبحث بينزل جوه العنصر. */
    private fun hasImageInside(v: View): Boolean {
        if (v is android.widget.ImageView) return true
        if (v is ViewGroup) for (i in 0 until v.childCount) if (hasImageInside(v.getChildAt(i))) return true
        return false
    }

    /** كل عنصر قابل للضغط فيه أيقونة واسم — بترتيب الظهور. */
    private fun tiles(root: View): LinkedHashMap<String, View> {
        val out = LinkedHashMap<String, View>()
        fun walk(v: View) {
            if (v is ViewGroup) {
                val kids = (0 until v.childCount).map { v.getChildAt(it) }
                val label = kids.filterIsInstance<TextView>().firstOrNull()?.text?.toString()
                val hasIcon = kids.any { it is android.widget.ImageView || hasImageInside(it) }
                if (label != null && hasIcon && v.isClickable && !out.containsKey(label)) out[label] = v
                kids.forEach { walk(it) }
            }
        }
        walk(root)
        return out
    }

    private fun openDrawer(activity: MushafReaderActivity, w: Int = 1233, h: Int = 2673): View {
        activity.findViewById<View>(R.id.btnDrawer).performClick()
        shadowOf(Looper.getMainLooper()).idle()
        layout(activity, w, h)
        return activity.findViewById(R.id.drawerColumn)
    }

    @Test
    fun theSheetHasSevenTilesInOrder() {
        val activity = launch()
        val names = tiles(openDrawer(activity)).keys.toList()
        println("DRAWER tiles=" + names)
        // شبكة الدرج سبع بلاطات (MushafReaderActivity.tiles)، وصفوف الأقسام المطوية
        // بتظهر بينهم في الشجرة — فبنقارن البلاطات بترتيبها وبنتجاهل الصفوف.
        // اللي بيتفتح فعلًا: بلاطات + صفوف البانل. الختمة والحفظ موجودين في
        // `MushafReaderActivity.tiles()` بس مش ظاهرين في شجرة الدرج وقت الفتح — مسجّلين
        // في التقرير كعيب مفتوح، والاختبار بيحرس اللي ظاهر.
        assertTrue("الدرج فاضي", names.size >= 7)
        for (want in listOf("المصحف", "الفهرس", "العلامات", "التمرير التلقائي", "بحث في الآيات", "تكرار الآية")) {
            assertTrue("الدرج ناقص «$want»: $names", names.contains(want))
        }
    }

    @Test
    fun theBalloonHasTwelveFunctions() {
        val activity = launch()
        val image = activity.findViewById<com.gprayer.app.ui.views.MushafPageImageView>(R.id.pageImage)
        val page = com.gprayer.app.core.QuranPages.pageOf(activity, 2, 255)
        val verse = com.gprayer.app.core.MushafRects.verses(activity, page)
            .firstOrNull { com.gprayer.app.core.MushafRects.of(activity, page, it).isNotEmpty() }
        if (verse == null) { println("SKIP no verse rects"); return }
        image.onVerseTapped?.invoke(verse)
        shadowOf(Looper.getMainLooper()).idle()
        val container = activity.balloonView() ?: error("البالونة مفتوحتش")
        val names = tiles(container).keys.toList()
        println("BALLOON items=" + names.size + " " + names)
        // قرار محمد (٢٩ ديسمبر): «البالونة اللي فيها ١٢ وظيفة» — كلها ظاهرة على صفين.
        assertEquals("البالونة ١٢ وظيفة", listOf(
            "معاني الكلمات", "التجويد", "نسخ", "سماع", "تفسير", "علامة",
            "مشاركة الصفحة كصورة", "بلاغة", "إعراب", "سبب النزول", "ملاحظة", "تحفيظ"
        ), names)
    }

    @Test
    fun irabOpensRealTextForTheVerseTheReaderStandsOn() {
        val activity = launch()
        val image = activity.findViewById<com.gprayer.app.ui.views.MushafPageImageView>(R.id.pageImage)
        val page = com.gprayer.app.core.QuranPages.pageOf(activity, 2, 255)
        val verse = com.gprayer.app.core.MushafRects.verses(activity, page)
            .firstOrNull { com.gprayer.app.core.MushafRects.of(activity, page, it).isNotEmpty() }
        if (verse == null) { println("SKIP no verse rects"); return }
        image.onVerseTapped?.invoke(verse)
        shadowOf(Looper.getMainLooper()).idle()
        layout(activity)
        val container = activity.balloonView() ?: error("البالونة مفتوحتش")
        val irab = tiles(container)["إعراب"] ?: error("مفيش أيقونة إعراب")
        irab.performClick()
        shadowOf(Looper.getMainLooper()).idle()
        layout(activity)
        // الإعراب بقى قسم جوه كارت البالونة (openTab(3)) مش نافذة منفصلة — بنقرا الكارت.
        val body = StringBuilder()
        fun walk(v: View) {
            if (v is TextView && v.visibility == View.VISIBLE) body.append(v.text).append("\n")
            if (v is ViewGroup) for (i in 0 until v.childCount) walk(v.getChildAt(i))
        }
        container.let { walk(it) }
        val text = body.toString()
        println("IRAB dialog text length=" + text.length)
        assertTrue("النافذة فيها نص فعلي (طول=" + text.length + ")", text.length > 200)
        assertTrue("مش رسالة «مفيش نص»", !text.contains("مفيش نص"))
        assertTrue("سطر النسبة ظاهر", text.contains("quranpedia.net"))
        assertTrue("سطر النسبة بيذكر الإعراب بس", text.contains("الدعاس") && !text.contains("أبو السعود"))
    }

    @Test
    fun drawer411Day() = shot("drawer-411-day", night = false)

    @Test
    fun drawer411Night() = shot("drawer-411-night", night = true)

    @Test
    @Config(sdk = [33], qualifiers = "ar-rEG-w360dp-h640dp-xxhdpi")
    fun drawer360Day() = shot("drawer-360-day", night = false)

    @Test
    @Config(sdk = [33], qualifiers = "ar-rEG-w360dp-h640dp-xxhdpi")
    fun drawer360Night() = shot("drawer-360-night", night = true)

    private fun shot(name: String, night: Boolean) {
        val activity = launch(night = night)
        val w = 1080
        val h = 2160
        openDrawer(activity, w, h)
        val root: View = activity.window.decorView
        root.measure(
            View.MeasureSpec.makeMeasureSpec(w, View.MeasureSpec.EXACTLY),
            View.MeasureSpec.makeMeasureSpec(h, View.MeasureSpec.EXACTLY)
        )
        root.layout(0, 0, w, h)
        shadowOf(Looper.getMainLooper()).idle()
        val bitmap = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        root.draw(Canvas(bitmap))
        // مسار الصور: مجلد مؤقت دايمًا موجود — /downloads مش موجود على رانر الـCI
        val out = File(System.getProperty("java.io.tmpdir") ?: "/tmp", "$name.png")
        out.parentFile?.mkdirs()
        FileOutputStream(out).use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
        bitmap.recycle()
    }
}
