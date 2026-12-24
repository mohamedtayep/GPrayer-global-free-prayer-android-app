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
import java.io.FileOutputStream

/**
 * SPEC (135): ترتيب الدرج التسعة، وبند الإعراب/البلاغة بيفتح على الآية اللي القارئ واقف عليها
 * بنص حقيقي مش «مفيش نص»، والبالونة رجعت ٨ أيقونات.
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

    private fun layout(activity: MushafReaderActivity) {
        val root: View = activity.window.decorView
        val w = 1233
        val h = 2673
        root.measure(
            View.MeasureSpec.makeMeasureSpec(w, View.MeasureSpec.EXACTLY),
            View.MeasureSpec.makeMeasureSpec(h, View.MeasureSpec.EXACTLY)
        )
        root.layout(0, 0, w, h)
        shadowOf(Looper.getMainLooper()).idle()
    }

    private fun labels(column: LinearLayout): List<String> {
        val out = ArrayList<String>()
        for (i in 0 until column.childCount) {
            val child = column.getChildAt(i)
            if (child is LinearLayout) {
                val row = child.getChildAt(0) as? LinearLayout ?: continue
                for (j in 0 until row.childCount) {
                    val t = row.getChildAt(j)
                    if (t is TextView) { out.add(t.text.toString()); break }
                }
            }
        }
        return out
    }

    private fun openDrawer(activity: MushafReaderActivity): LinearLayout {
        activity.findViewById<View>(R.id.btnDrawer).performClick()
        shadowOf(Looper.getMainLooper()).idle()
        layout(activity)
        return activity.findViewById(R.id.drawerColumn)
    }

    @Test
    fun theNineItemsComeInTheOrderHeAskedFor() {
        val activity = launch()
        val column = openDrawer(activity)
        val all = labels(column)
        println("DRAWER labels=" + all)
        val want = listOf("المصحف", "الفهرس", "اختيار القارئ", "الختمة", "الحفظ",
            "سجل القراءة والعلامات", "إعراب", "بلاغة", "التجويد")
        val first = all.take(want.size)
        assertEquals("ترتيب أول تسعة بنود", want, first)
    }

    @Test
    fun irabOpensRealTextForTheVerseTheReaderStandsOn() {
        val activity = launch()
        val column = openDrawer(activity)
        val rows = ArrayList<View>()
        for (i in 0 until column.childCount) {
            val child = column.getChildAt(i) as? LinearLayout ?: continue
            val row = child.getChildAt(0) as? LinearLayout ?: continue
            val name = (0 until row.childCount).map { row.getChildAt(it) }
                .filterIsInstance<TextView>().firstOrNull()?.text?.toString()
            if (name == "إعراب") rows.add(row)
        }
        assertTrue("لقيت صف الإعراب", rows.isNotEmpty())
        rows[0].performClick()
        shadowOf(Looper.getMainLooper()).idle()
        val dialog = ShadowAlertDialog.getLatestAlertDialog()
        assertNotNull("نافذة الإعراب اتفتحت", dialog)
        val body = StringBuilder()
        fun walk(v: View) {
            if (v is TextView) body.append(v.text).append("\n")
            if (v is ViewGroup) for (i in 0 until v.childCount) walk(v.getChildAt(i))
        }
        dialog!!.window!!.decorView.let { walk(it) }
        val text = body.toString()
        println("IRAB dialog text length=" + text.length + " head=" + text.take(120).replace("\n", " | "))
        assertTrue("النافذة فيها نص فعلي (طول=" + text.length + ")", text.length > 200)
        assertTrue("مش رسالة «مفيش نص»", !text.contains("مفيش نص"))
        assertTrue("سطر النسبة بيذكر الإعراب بس", text.contains("الدعاس") && !text.contains("أبو السعود"))
    }

    @Test
    fun theBalloonIsBackToEightIcons() {
        val activity = launch()
        val image = activity.findViewById<com.gprayer.app.ui.views.MushafPageImageView>(R.id.pageImage)
        val verse = com.gprayer.app.core.MushafRects.verses(activity, 42)
            .firstOrNull { com.gprayer.app.core.MushafRects.of(activity, 42, it).isNotEmpty() }
        if (verse == null) { println("SKIP no verse rects"); return }
        image.onVerseTapped?.invoke(verse)
        shadowOf(Looper.getMainLooper()).idle()
        val container = activity.balloonView() ?: error("البالونة مفتوحتش")
        val row = (container as LinearLayout).getChildAt(0) as ViewGroup
        val flow = row.getChildAt(0) as ViewGroup
        println("BALLOON icons=" + flow.childCount)
        assertEquals("البالونة ٨ أيقونات", 8, flow.childCount)
    }

    @Test
    fun drawerDay() = shot("drawer-day", night = false)

    @Test
    fun drawerNight() = shot("drawer-night", night = true)

    private fun shot(name: String, night: Boolean) {
        val activity = launch(night = night)
        openDrawer(activity)
        val root: View = activity.window.decorView
        val w = 1233
        val h = 2673
        root.measure(
            View.MeasureSpec.makeMeasureSpec(w, View.MeasureSpec.EXACTLY),
            View.MeasureSpec.makeMeasureSpec(h, View.MeasureSpec.EXACTLY)
        )
        root.layout(0, 0, w, h)
        shadowOf(Looper.getMainLooper()).idle()
        val bitmap = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        root.draw(Canvas(bitmap))
        FileOutputStream("/downloads/$name.png").use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
        bitmap.recycle()
    }
}
