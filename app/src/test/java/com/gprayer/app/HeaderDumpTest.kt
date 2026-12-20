package com.gprayer.app

import android.content.Context
import android.content.Intent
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

/** Prints the reader's view tree so the header and the page column can be read, not guessed. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33], qualifiers = "ar-rEG-w411dp-h891dp-xxhdpi")
class HeaderDumpTest {

    @Test
    fun dump() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        System.clearProperty("qcf.font.dir")
        val packDir = java.io.File(context.filesDir, "qcf").apply { mkdirs() }
        val pack = java.io.File("/tmp/qcf-10.zip")
        if (pack.isFile && !java.io.File(packDir, "qcf-10.zip").isFile) {
            pack.copyTo(java.io.File(packDir, "qcf-10.zip"), overwrite = true)
        }
        Prefs.init(context)
        Prefs.language = "ar"
        Prefs.translationOn = false
        Prefs.translationPrimary = false
        val intent = Intent(context, QuranReaderActivity::class.java)
            .putExtra(QuranReaderActivity.EXTRA_PAGE, 1)
        val root: View = Robolectric.buildActivity(QuranReaderActivity::class.java, intent)
            .setup().get().window.decorView
        shadowOf(Looper.getMainLooper()).idle()
        root.measure(
            View.MeasureSpec.makeMeasureSpec(1080, View.MeasureSpec.EXACTLY),
            View.MeasureSpec.makeMeasureSpec(1900, View.MeasureSpec.EXACTLY)
        )
        root.layout(0, 0, 1080, 1900)
        shadowOf(Looper.getMainLooper()).idle()
        fun walk(view: View, depth: Int) {
            if (depth > 14) return
            val id = try {
                if (view.id == View.NO_ID) "" else view.resources.getResourceEntryName(view.id)
            } catch (e: Exception) {
                "id${view.id}"
            }
            val bg = view.background?.javaClass?.simpleName ?: "-"
            val text = (view as? TextView)?.text?.toString()?.replace("\n", " ")?.take(40) ?: ""
            println(
                " ".repeat(depth * 2) + view.javaClass.simpleName + " id=" + id +
                    " tag=" + view.tag + " bg=" + bg +
                    " y=" + view.top + ".." + view.bottom + " x=" + view.left + ".." + view.right +
                    (if (text.isNotEmpty()) " text=$text" else "")
            )
            if (view is ViewGroup) for (i in 0 until view.childCount) walk(view.getChildAt(i), depth + 1)
        }
        val probe = com.gprayer.app.core.TranslationRepository.forDisplay("(\u0661) hello[\u0662] world")
        println("PROBE=" + probe.map { "U+%04X".format(it.code) }.joinToString(" "))
        val raw = com.gprayer.app.core.TranslationRepository.ayah(context, 1, 1)
        println("RAW=" + raw.take(10).map { "U+%04X".format(it.code) }.joinToString(" "))
        println("CLEAN=" + com.gprayer.app.core.TranslationRepository.forDisplay(raw).take(10).map { "U+%04X".format(it.code) }.joinToString(" "))
        fun findPage(v: View): View? {
            if (v.tag is String && (v.tag as String).startsWith("text_")) return v
            if (v is ViewGroup) for (i in 0 until v.childCount) findPage(v.getChildAt(i))?.let { return it }
            return null
        }
        val pageView = findPage(root)
        println("PAGEVIEW=" + (pageView?.javaClass?.simpleName ?: "none"))
        if (pageView is ViewGroup) {
            for (i in 0 until pageView.childCount) {
                val c = pageView.getChildAt(i)
                println("  child" + i + "=" + c.javaClass.simpleName + " h=" + c.height)
                if (c is ViewGroup) for (j in 0 until c.childCount) {
                    val t = c.getChildAt(j)
                    println("    sub" + j + "=" + t.javaClass.simpleName + " h=" + t.height +
                        " pad=" + t.paddingTop + "/" + t.paddingBottom)
                    if (t is TextView) {
                        println("      tv size=" + t.textSize + " spacing=" + t.lineSpacingExtra +
                            " lines=" + (t.layout?.lineCount ?: -1) +
                            " layoutH=" + (t.layout?.height ?: -1))
                    }
                }
            }
        }
        walk(root, 0)
        fun texts(view: View, out: MutableList<TextView>) {
            if (view is TextView) out.add(view)
            if (view is ViewGroup) for (i in 0 until view.childCount) texts(view.getChildAt(i), out)
        }
        val all = ArrayList<TextView>()
        texts(root, all)
        for (tv in all) {
            val t = tv.text.toString()
            if (t.isEmpty()) continue
            val cps = t.take(12).map { "U+%04X".format(it.code) }.joinToString(" ")
            println("TXT len=" + t.length + " size=" + tv.textSize + " cps=" + cps)
        }
    }
}
