package com.gprayer.app

import android.content.ClipboardManager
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
import org.robolectric.shadows.ShadowDialog
import org.robolectric.shadows.ShadowToast

/** كل أيقونة في البالونة: تعمل إيه فعلاً؟ */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33], qualifiers = "ar-rEG-w360dp-h780dp-xxhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class BalloonIconsTest {

    private val context: Context get() = ApplicationProvider.getApplicationContext()

    private fun longTexts(v: View, out: MutableList<Int>) {
        if (v is TextView) out.add(v.text?.length ?: 0)
        if (v is ViewGroup) for (i in 0 until v.childCount) longTexts(v.getChildAt(i), out)
    }

    @Test
    fun everyIcon() {
        com.gprayer.app.core.Fonts.renderOverride = true
        Prefs.init(context); Prefs.onboarded = true; Prefs.mushafTextMode = true; Prefs.nightTheme = false
        val intent = android.content.Intent(context, QuranReaderActivity::class.java)
            .putExtra(QuranReaderActivity.EXTRA_SURAH, 2)
            .putExtra(QuranReaderActivity.EXTRA_AYAH, 255)
        val a = Robolectric.buildActivity(QuranReaderActivity::class.java, intent).setup().get()
        val root = a.window.decorView
        root.measure(
            View.MeasureSpec.makeMeasureSpec(1080, View.MeasureSpec.EXACTLY),
            View.MeasureSpec.makeMeasureSpec(2340, View.MeasureSpec.EXACTLY)
        )
        root.layout(0, 0, 1080, 2340)
        shadowOf(Looper.getMainLooper()).idle()
        a.openVerseForTest(2, 255)
        shadowOf(Looper.getMainLooper()).idle()
        val b = a.balloonForTest() ?: throw AssertionError("no balloon")
        val names = arrayOf("معاني الكلمات", "التجويد", "نسخ", "سماع", "تفسير", "علامة", "مشاركة", "بلاغة", "إعراب", "سبب النزول")
        val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
        var lastBookmark = Prefs.quranBookmarkSurah to Prefs.quranBookmarkAyah
        var lastTajweed = Prefs.tajweed
        for (i in 0..9) {
            val before = ArrayList<Int>(); longTexts(b.container, before)
            val err = runCatching { b.tapForTest(i) }.exceptionOrNull()?.let { it.javaClass.simpleName + ":" + (it.message ?: "") }
            shadowOf(Looper.getMainLooper()).idle()
            root.measure(
                View.MeasureSpec.makeMeasureSpec(1080, View.MeasureSpec.EXACTLY),
                View.MeasureSpec.makeMeasureSpec(2340, View.MeasureSpec.EXACTLY)
            )
            root.layout(0, 0, 1080, 2340)
            shadowOf(Looper.getMainLooper()).idle()
            val after = ArrayList<Int>(); longTexts(b.container, after)
            val dlg = ShadowDialog.getLatestDialog()
            val started = runCatching { shadowOf(a).nextStartedActivity }.getOrNull()
            val clip = runCatching { cm.primaryClip?.getItemAt(0)?.text?.length ?: 0 }.getOrDefault(-1)
            val toast = runCatching { ShadowToast.getTextOfLatestToast() }.getOrNull()
            val bookmark = Prefs.quranBookmarkSurah to Prefs.quranBookmarkAyah
            val tajweed = Prefs.tajweed
            val cards = ArrayList<Int>()
            for (k in 0 until b.container.childCount) {
                val c = b.container.getChildAt(k)
                if (c !is TextView) { val t = ArrayList<Int>(); longTexts(c, t); if (t.any { it > 200 }) cards.add(t.filter { it > 200 }.max()) }
            }
            println("ICON $i [" + names[i] + "] err=" + (err ?: "-") +
                " texts=" + before.size + "->" + after.size +
                " long=" + cards.joinToString(",") +
                " dlg=" + (dlg?.javaClass?.simpleName ?: "-") +
                " started=" + (started?.action ?: "-") +
                " clipLen=" + clip +
                " toast=" + (toast ?: "-") +
                " bookmark=" + bookmark.first + ":" + bookmark.second + "(was " + lastBookmark.first + ":" + lastBookmark.second + ")" +
                " tajweed=" + tajweed + "(was " + lastTajweed + ")")
            lastBookmark = bookmark
            lastTajweed = tajweed
            runCatching { dlg?.dismiss() }
            if (started != null) println("ICON $i started-data=" + started.dataString)
        }
    }
}
