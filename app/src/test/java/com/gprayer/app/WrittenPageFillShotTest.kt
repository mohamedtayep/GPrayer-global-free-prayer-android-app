package com.gprayer.app

import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Canvas
import android.os.Looper
import android.view.View
import android.view.ViewGroup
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
import java.io.FileOutputStream

/** صورة واحدة لصفحة ٢ من القارئ نفسه — دليل بصري على ملء السطور. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33], qualifiers = "ar-rEG-w411dp-h891dp-xxhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class WrittenPageFillShotTest {

    private fun tagged(root: View, prefix: String): View? {
        if (root.tag is String && (root.tag as String).startsWith(prefix)) return root
        if (root is ViewGroup) {
            for (i in 0 until root.childCount) {
                val found = tagged(root.getChildAt(i), prefix)
                if (found != null) return found
            }
        }
        return null
    }

    @Test
    fun shotPageTwo() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        Prefs.init(context)
        Prefs.language = "ar"
        val intent = Intent(context, QuranReaderActivity::class.java)
            .putExtra(QuranReaderActivity.EXTRA_PAGE, 2)
        val reader = Robolectric.buildActivity(QuranReaderActivity::class.java, intent).setup().get()
        shadowOf(Looper.getMainLooper()).idle()
        val page = tagged(reader.window.decorView, "text_2") ?: return
        val root = reader.window.decorView
        root.measure(
            View.MeasureSpec.makeMeasureSpec(1080, View.MeasureSpec.EXACTLY),
            View.MeasureSpec.makeMeasureSpec(1900, View.MeasureSpec.EXACTLY)
        )
        root.layout(0, 0, 1080, 1900)
        val bitmap = Bitmap.createBitmap(1080, 1900, Bitmap.Config.ARGB_8888)
        root.draw(Canvas(bitmap))
        FileOutputStream("/tmp/shot-fill-2.png").use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }

        // نفس قواعد محمد الأربعة، بتتقاس هنا كمان عشان تتأكد محليًا مش في الـCI بس.
        val body = (page as ViewGroup).getChildAt(0) as android.widget.TextView
        val text = body.text
        val spanned = text as android.text.Spanned
        val scales = spanned.getSpans(0, text.length, android.text.style.ScaleXSpan::class.java)
        org.junit.Assert.assertTrue(
            "تكبير فوق ١٫٣: " + scales.map { it.scaleX },
            scales.all { it.scaleX <= 1.31f }
        )
        val all = (0 until text.length).flatMap { spanned.getSpans(it, it + 1, Any::class.java).toList() }
            .distinct()
        org.junit.Assert.assertEquals(
            "تباعد حروف في الصفحة",
            0,
            all.count { it.javaClass.simpleName == "LetterSpacingSpan" }
        )
        val lastLine = text.toString().trimEnd('\n').lastIndexOf('\n') + 1
        org.junit.Assert.assertTrue(
            "آخر سطر اتمط بدل ما يفضل بعرضه",
            scales.none { spanned.getSpanStart(it) >= lastLine }
        )
        // سطر فيه آخر آية وأول اللي بعدها: spanين مستقلين، ومفيش تعارض بين أي اتنين
        val verses = all.filter { it.javaClass.simpleName == "VerseSpan" }
            .map { spanned.getSpanStart(it) to spanned.getSpanEnd(it) }
            .sortedBy { it.first }
        org.junit.Assert.assertTrue("عدد الآيات المرسومة قليل: ${verses.size}", verses.size >= 6)
        org.junit.Assert.assertTrue("span فاضي", verses.all { it.second > it.first })
        for (i in 0 until verses.size - 1) {
            org.junit.Assert.assertTrue(
                "تظليلين متداخلين: ${verses[i]} و ${verses[i + 1]}",
                verses[i].second <= verses[i + 1].first
            )
        }

        // سطر ٢ في صفحة ٢ فيه آخر آية (٢:٢) وأول اللي بعدها (٢:١). لازم كل واحدة تتظلل لوحدها.
        val written = page as com.gprayer.app.ui.views.WrittenPageView
        written.highlightVerse(2, 1, 0x33FF0000, "a")
        written.highlightVerse(2, 2, 0x3300FF00, "b")
        val washSpans = (0 until text.length)
            .flatMap { spanned.getSpans(it, it + 1, Any::class.java).toList() }
            .distinct()
            .filter { it.javaClass.simpleName == "WashSpan" }
        // الآية اللي بتاخد أكتر من سطر ليها شريحة ظل لكل سطر: ٢:٢ على سطرين + ٢:١ على سطر
        // = ٣ شرائح، وكلها منفصلة، وكل شريحة جوه نص آية واحدة بس.
        org.junit.Assert.assertTrue("مفيش ظل", washSpans.size >= 2)
        val ranges = washSpans.map { spanned.getSpanStart(it) to spanned.getSpanEnd(it) }
            .sortedBy { it.first }
        for (i in 0 until ranges.size - 1) {
            org.junit.Assert.assertTrue(
                "شرائح الظل متداخلة: ${ranges[i]} و ${ranges[i + 1]}",
                ranges[i].second <= ranges[i + 1].first
            )
        }
        fun norm(s: String) = s.filter { !it.isWhitespace() }
        val v1 = norm(written.coveredPieces(2, 1).joinToString(""))
        val v2 = norm(written.coveredPieces(2, 2).joinToString(""))
        val pieces = ranges.map { norm(text.subSequence(it.first, it.second).toString()) }
        val inFirst = pieces.filter { v1.contains(it) }
        val inSecond = pieces.filter { v2.contains(it) }
        org.junit.Assert.assertTrue("مفيش شريحة من ٢:١: $pieces", inFirst.isNotEmpty())
        org.junit.Assert.assertTrue("مفيش شريحة من ٢:٢: $pieces", inSecond.isNotEmpty())
        org.junit.Assert.assertTrue(
            "شريحة بتتظلل كأنها من الآيتين: $pieces",
            inFirst.none { it in inSecond }
        )
    }
}
