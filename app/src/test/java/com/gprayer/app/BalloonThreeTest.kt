package com.gprayer.app

import android.content.ClipboardManager
import android.content.Context
import android.os.Looper
import android.view.View
import android.view.ViewGroup
import androidx.test.core.app.ApplicationProvider
import com.gprayer.app.core.Prefs
import com.gprayer.app.core.ReadingHistory
import com.gprayer.app.ui.QuranReaderActivity
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import org.robolectric.shadows.ShadowToast

/** نسخ / سماع / علامة: هل بيعملوا الشغل الحقيقي؟ */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33], qualifiers = "ar-rEG-w360dp-h780dp-xxhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class BalloonThreeTest {

    private val context: Context get() = ApplicationProvider.getApplicationContext()

    private fun ids(v: View, out: MutableList<String>) {
        val id = try { v.resources.getResourceEntryName(v.id) } catch (e: Exception) { null }
        if (id != null && v.visibility == View.VISIBLE) out.add(id)
        if (v is ViewGroup) for (i in 0 until v.childCount) ids(v.getChildAt(i), out)
    }

    @Test
    fun copyListenMark() {
        com.gprayer.app.core.Fonts.renderOverride = true
        Prefs.init(context); Prefs.onboarded = true; Prefs.mushafTextMode = true; Prefs.nightTheme = false
        val intent = android.content.Intent(context, QuranReaderActivity::class.java)
            .putExtra(QuranReaderActivity.EXTRA_SURAH, 2)
            .putExtra(QuranReaderActivity.EXTRA_AYAH, 255)
        val a = Robolectric.buildActivity(QuranReaderActivity::class.java, intent).setup().get()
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
        a.openVerseForTest(2, 255)
        shadowOf(Looper.getMainLooper()).idle()
        val b = a.balloonForTest() ?: throw AssertionError("no balloon")

        // ---- نسخ: بننده الدالة نفسها ونقرا الحافظة
        val clip = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
        val copyErr = runCatching { b.copyAyah() }.exceptionOrNull()
        shadowOf(Looper.getMainLooper()).idle()
        val clipText = runCatching { clip.primaryClip?.getItemAt(0)?.text?.toString() }.getOrNull()
        println("THREE copy err=" + (copyErr?.let { it.javaClass.name + ":" + it.message } ?: "none") +
            " clipLen=" + (clipText?.length ?: -1) +
            " clipHead=" + (clipText?.take(30) ?: "null") +
            " toast=" + (ShadowToast.getTextOfLatestToast() ?: "-").length)

        // ---- علامة: الدالة الحقيقية + اللي بتتخزن
        val marksBefore = ReadingHistory.marks(context).size
        val markErr = runCatching { b.tapForTest(5) }.exceptionOrNull()
        shadowOf(Looper.getMainLooper()).idle()
        val marksAfter = ReadingHistory.marks(context)
        val has255 = marksAfter.any { it.surah == 2 && it.ayah == 255 }
        println("THREE mark err=" + (markErr?.let { it.javaClass.name + ":" + it.message } ?: "none") +
            " marks=" + marksBefore + "->" + marksAfter.size +
            " has2:255=" + has255 +
            " continue=" + Prefs.continueSurah + ":" + Prefs.continueAyah +
            " toastLen=" + (ShadowToast.getTextOfLatestToast() ?: "-").length)

        // ---- سماع: المشغل لازم يطلع
        val before = ArrayList<String>(); ids(root, before)
        val listenErr = runCatching { b.tapForTest(3) }.exceptionOrNull()
        layout()
        val after = ArrayList<String>(); ids(root, after)
        val appeared = after.filter { !before.contains(it) }
        println("THREE listen err=" + (listenErr?.let { it.javaClass.name + ":" + it.message } ?: "none") +
            " newIds=" + appeared.joinToString(",") +
            " balloonVisible=" + (b.container.visibility == View.VISIBLE) +
            " balloonKids=" + b.container.childCount)
        appeared.take(12).forEach { println("THREE listen id=" + it) }
    }
}
