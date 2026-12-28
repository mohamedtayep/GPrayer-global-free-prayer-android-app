package com.gprayer.app

import android.content.Context
import android.os.Looper
import android.view.View
import android.view.ViewGroup
import android.widget.TextView
import androidx.test.core.app.ApplicationProvider
import com.gprayer.app.core.Prefs
import com.gprayer.app.ui.QuranReaderActivity
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** نص شجرة البالونة بعد الدوس على كل أيقونة: النص وطوله وحالة الرؤية والارتفاع. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33], qualifiers = "ar-rEG-w360dp-h780dp-xxhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class BalloonTreeTest {

    private val context: Context get() = ApplicationProvider.getApplicationContext()

    private fun walk(v: View, out: MutableList<TextView>) {
        if (v is TextView) out.add(v)
        if (v is ViewGroup) for (i in 0 until v.childCount) walk(v.getChildAt(i), out)
    }

    private fun report(a: QuranReaderActivity, tag: String) {
        val root = a.window.decorView
        root.measure(
            View.MeasureSpec.makeMeasureSpec(1080, View.MeasureSpec.EXACTLY),
            View.MeasureSpec.makeMeasureSpec(2340, View.MeasureSpec.EXACTLY)
        )
        root.layout(0, 0, 1080, 2340)
        shadowOf(Looper.getMainLooper()).idle()
        val views = ArrayList<TextView>()
        walk(root, views)
        // كل النصوص جوه البالونة نفسها، مهما كان طولها
        val balloon = a.balloonForTest()?.container
        val inside = ArrayList<TextView>()
        if (balloon != null) walk(balloon, inside)
        println("ALLB $tag texts=" + inside.size)
        inside.take(14).forEach { tv ->
            println("ALLB $tag [" + tv.text?.toString()?.replace('\n', ' ')?.take(40) + "] len=" +
                (tv.text?.length ?: 0) + " vis=" + tv.visibility + " h=" + tv.height)
        }
        val bodies = views.filter { (it.text?.length ?: 0) > 40 }
        println("TREE $tag bodies=" + bodies.size)
        bodies.take(4).forEach { tv ->
            val t = tv.text?.toString().orEmpty().replace('\n', ' ')
            println("TREE $tag len=" + t.length + " vis=" + tv.visibility + " h=" + tv.height +
                " text=" + t.take(60))
        }
        if (bodies.isEmpty()) println("TREE $tag NO LONG TEXT ANYWHERE")
    }

    @Test
    fun tafsirWordsAsbab() {
        com.gprayer.app.core.Fonts.renderOverride = true
        Prefs.init(context); Prefs.onboarded = true; Prefs.mushafTextMode = true; Prefs.nightTheme = true
        val intent = android.content.Intent(context, QuranReaderActivity::class.java)
            .putExtra(QuranReaderActivity.EXTRA_SURAH, 2)
            .putExtra(QuranReaderActivity.EXTRA_AYAH, 255)
        val a = Robolectric.buildActivity(QuranReaderActivity::class.java, intent).setup().get()
        a.window.decorView.measure(
            View.MeasureSpec.makeMeasureSpec(1080, View.MeasureSpec.EXACTLY),
            View.MeasureSpec.makeMeasureSpec(2340, View.MeasureSpec.EXACTLY)
        )
        a.window.decorView.layout(0, 0, 1080, 2340)
        shadowOf(Looper.getMainLooper()).idle()

        a.openVerseForTest(2, 255)
        shadowOf(Looper.getMainLooper()).idle()
        val b = a.balloonForTest() ?: throw AssertionError("no balloon")
        report(a, "after-open")

        // بنية الحاوية نفسها: كام طفل، وإيه أنواعهم وحالة رؤيتهم
        val cont = b.container
        println("CONT children=" + cont.childCount + " vis=" + cont.visibility)
        for (i in 0 until cont.childCount) {
            val c = cont.getChildAt(i)
            println("CONT  child $i " + c.javaClass.simpleName + " vis=" + c.visibility +
                " h=" + c.height + " kids=" + ((c as? ViewGroup)?.childCount ?: -1))
        }
        b.tapForTest(4)   // تفسير
        shadowOf(Looper.getMainLooper()).idle()
        println("CONT after-tap children=" + cont.childCount)
        for (i in 0 until cont.childCount) {
            val c = cont.getChildAt(i)
            val kids = (c as? ViewGroup)?.childCount ?: -1
            println("CONT  after $i " + c.javaClass.simpleName + " vis=" + c.visibility + " h=" + c.height + " kids=" + kids)
        }
        shadowOf(Looper.getMainLooper()).idle()
        report(a, "tafsir")

        b.tapForTest(0)   // معاني الكلمات
        shadowOf(Looper.getMainLooper()).idle()
        report(a, "words")

        b.tapForTest(9)   // سبب النزول
        shadowOf(Looper.getMainLooper()).idle()
        report(a, "asbab")
    }
}
