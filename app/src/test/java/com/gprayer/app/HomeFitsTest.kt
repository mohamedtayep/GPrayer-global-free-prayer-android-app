package com.gprayer.app

import android.view.View
import android.widget.ImageView
import android.widget.ScrollView
import android.widget.TextView
import androidx.test.core.app.ApplicationProvider
import com.gprayer.app.core.Prefs
import com.gprayer.app.ui.MainActivity
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

/**
 * شاشة المواقيت على تليفون ٧٢٠×١٦٠٠: كل حاجة تدخل من غير تمرير، وأيقونات الشريط ٢٢dp
 * والنص ١٠sp (قرار محمد ٣٠ ديسمبر: الكارت أصغر والأيقونات أكبر).
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33], qualifiers = "ar-rEG-w360dp-h800dp-xxhdpi")
class HomeFitsTest {

    private fun open(): android.app.Activity {
        val context = ApplicationProvider.getApplicationContext<android.content.Context>()
        Prefs.init(context)
        Prefs.language = "ar"
        Prefs.continuePage = 120
        val activity = Robolectric.buildActivity(MainActivity::class.java).setup().get()
        shadowOf(android.os.Looper.getMainLooper()).idle()
        val root: View = activity.window.decorView
        val width = activity.resources.displayMetrics.widthPixels
        val height = activity.resources.displayMetrics.heightPixels
        root.measure(
            View.MeasureSpec.makeMeasureSpec(width, View.MeasureSpec.EXACTLY),
            View.MeasureSpec.makeMeasureSpec(height, View.MeasureSpec.EXACTLY)
        )
        root.layout(0, 0, width, height)
        shadowOf(android.os.Looper.getMainLooper()).idle()
        return activity
    }

    @Test
    fun everythingFitsWithoutScrolling() {
        val activity = open()
        val scroll = activity.window.decorView.findScrollView()
        assertTrue("مفيش ScrollView", scroll != null)
        val content = scroll!!.getChildAt(0)
        val viewport = scroll.height
        assertTrue("المحتوى أطول من الشاشة: content=${content.height} viewport=$viewport",
            content.height <= viewport + 4)
    }

    @Test
    fun theBottomBarIconsAreBackToTwentyTwoDp() {
        val activity = open()
        val bar = activity.findViewById<View>(R.id.bottomTabs)
        assertTrue("مفيش شريط سفلي", bar != null)
        val density = activity.resources.displayMetrics.density
        val icons = ArrayList<ImageView>()
        fun walk(v: View) {
            if (v is ImageView) icons.add(v)
            if (v is android.view.ViewGroup) for (i in 0 until v.childCount) walk(v.getChildAt(i))
        }
        walk(bar!!)
        assertTrue("مفيش أيقونات في الشريط", icons.size >= 4)
        val expected = (22 * density).toInt()
        for (icon in icons.take(4)) {
            assertTrue("أيقونة ${icon.width}px مش 22dp ($expected)", kotlin.math.abs(icon.layoutParams.width - expected) <= 2)
        }
        val labels = ArrayList<TextView>()
        fun walkText(v: View) {
            if (v is TextView) labels.add(v)
            if (v is android.view.ViewGroup) for (i in 0 until v.childCount) walkText(v.getChildAt(i))
        }
        walkText(bar)
        assertTrue("مفيش تسميات في الشريط", labels.isNotEmpty())
        assertTrue("خط التسمية ${labels.first().textSize} مش 10sp",
            kotlin.math.abs(labels.first().textSize - 10f * activity.resources.displayMetrics.scaledDensity) < 1f)
    }

    private fun View.findScrollView(): ScrollView? {
        if (this is ScrollView) return this
        if (this is android.view.ViewGroup) {
            for (i in 0 until childCount) getChildAt(i).findScrollView()?.let { return it }
        }
        return null
    }
}
