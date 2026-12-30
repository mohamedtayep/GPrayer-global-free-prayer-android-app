package com.gprayer.app

import android.app.Activity
import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.os.Looper
import android.view.View
import android.view.ViewGroup
import android.widget.TextView
import androidx.test.core.app.ApplicationProvider
import com.gprayer.app.core.Prefs
import com.gprayer.app.ui.MushafReaderActivity
import com.gprayer.app.ui.QuranReaderActivity
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File
import java.io.FileOutputStream

/** لقطة لقائمة القرّاء المنسدلة جوه الدرج في القارئين. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33], qualifiers = "ar-rEG-w360dp-h780dp-xxhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class AccordionShotsTest {

    private val out = File("/tmp/shots").apply { mkdirs() }
    private val context: Context get() = ApplicationProvider.getApplicationContext()

    private fun shoot(activity: Activity, name: String) {
        val root = activity.window.decorView
        root.measure(
            View.MeasureSpec.makeMeasureSpec(1080, View.MeasureSpec.EXACTLY),
            View.MeasureSpec.makeMeasureSpec(2340, View.MeasureSpec.EXACTLY)
        )
        root.layout(0, 0, 1080, 2340)
        shadowOf(Looper.getMainLooper()).idle()
        val bmp = Bitmap.createBitmap(1080, 2340, Bitmap.Config.ARGB_8888)
        root.draw(Canvas(bmp))
        FileOutputStream(File(out, "$name.png")).use { bmp.compress(Bitmap.CompressFormat.PNG, 100, it) }
        println("SHOT $name")
    }

    private fun clickRowStartingWith(root: View, prefix: String): Boolean {
        val tv = findText(root, prefix) ?: return false
        var v: View? = tv
        while (v != null && !v.isClickable) v = v.parent as? View
        if (v == null) return false
        v.performClick()
        return true
    }

    private fun dumpTexts(v: View, pad: String) {
        if (v is TextView) println("TXTV " + pad + (v.text ?: ""))
        if (v is ViewGroup) for (i in 0 until v.childCount) dumpTexts(v.getChildAt(i), "$pad ")
    }

    private fun findText(v: View, prefix: String): TextView? {
        if (v is TextView && v.text?.toString()?.startsWith(prefix) == true) return v
        if (v is ViewGroup) {
            for (i in 0 until v.childCount) findText(v.getChildAt(i), prefix)?.let { return it }
        }
        return null
    }

    @Test
    fun imageReaderAccordion() {
        com.gprayer.app.core.Fonts.renderOverride = true
        Prefs.init(context); Prefs.onboarded = true; Prefs.mushafTextMode = false; Prefs.nightTheme = true
        val a = Robolectric.buildActivity(MushafReaderActivity::class.java).setup().get()
        val root = a.window.decorView
        root.measure(
            View.MeasureSpec.makeMeasureSpec(1080, View.MeasureSpec.EXACTLY),
            View.MeasureSpec.makeMeasureSpec(2340, View.MeasureSpec.EXACTLY)
        )
        root.layout(0, 0, 1080, 2340)
        shadowOf(Looper.getMainLooper()).idle()
        a.openDrawerForTest()
        shadowOf(Looper.getMainLooper()).idle()
        assertTrue("reciter row not found", clickRowStartingWith(root, "اختيار القارئ"))
        shadowOf(Looper.getMainLooper()).idle()
        shoot(a, "95-image-reciter-list")
    }

    @Test
    fun textReaderAccordion() {
        com.gprayer.app.core.Fonts.renderOverride = true
        Prefs.init(context); Prefs.onboarded = true; Prefs.mushafTextMode = true; Prefs.nightTheme = true
        val a = Robolectric.buildActivity(QuranReaderActivity::class.java).setup().get()
        val root = a.window.decorView
        root.measure(
            View.MeasureSpec.makeMeasureSpec(1080, View.MeasureSpec.EXACTLY),
            View.MeasureSpec.makeMeasureSpec(2340, View.MeasureSpec.EXACTLY)
        )
        root.layout(0, 0, 1080, 2340)
        shadowOf(Looper.getMainLooper()).idle()
        a.openPanel()
        shadowOf(Looper.getMainLooper()).idle()
        assertTrue("panel did not open", a.isPanelOpenForTest())
        // سطر القرّاء هو اللي فيه فاصل ثم اسم القارئ — مش عنوان الدرج
        val clicked = clickRowStartingWith(root, "اختيار القارئ ·")
        if (!clicked) dumpTexts(root, "")
        assertTrue("reciter row not found", clicked)
        shadowOf(Looper.getMainLooper()).idle()
        shoot(a, "96-text-reciter-list")
    }

    /** لقطة تانية من كود 230: الدرج النصي مفتوح والقائمة مقفولة — بتورّي العنوان والصفوف السبعة. */
    @Test
    fun textReaderDrawerClosed() {
        com.gprayer.app.core.Fonts.renderOverride = true
        Prefs.init(context); Prefs.onboarded = true; Prefs.mushafTextMode = true; Prefs.nightTheme = true
        val a = Robolectric.buildActivity(QuranReaderActivity::class.java).setup().get()
        val root = a.window.decorView
        root.measure(
            View.MeasureSpec.makeMeasureSpec(1080, View.MeasureSpec.EXACTLY),
            View.MeasureSpec.makeMeasureSpec(2340, View.MeasureSpec.EXACTLY)
        )
        root.layout(0, 0, 1080, 2340)
        shadowOf(Looper.getMainLooper()).idle()
        a.openPanel()
        shadowOf(Looper.getMainLooper()).idle()
        assertTrue("panel did not open", a.isPanelOpenForTest())
        val titles = mutableListOf<String>()
        collectRowTexts(root, titles)
        println("TEXTDRAWER " + titles.joinToString(" | "))
        shoot(a, "97-text-drawer-closed")
    }

    private fun collectRowTexts(v: View, out: MutableList<String>) {
        if (v is TextView) {
            val t = v.text?.toString() ?: ""
            if (t.length in 3..40) out.add(t)
        }
        if (v is ViewGroup) for (i in 0 until v.childCount) collectRowTexts(v.getChildAt(i), out)
    }
}
