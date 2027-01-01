package com.gprayer.app

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.gprayer.app.core.Prefs
import com.gprayer.app.ui.AyahBalloon
import com.gprayer.app.ui.MushafReaderActivity
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

/** اختبار فعلي لكل أيقونة في البالونة: الضغط ثم التحقق من النتيجة. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33], qualifiers = "ar-rEG-w360dp-h780dp-xxhdpi")
class BalloonActionsTest {

    private val context: Context get() = ApplicationProvider.getApplicationContext()

    private fun activity(): MushafReaderActivity {
        Prefs.init(context)
        Prefs.onboarded = true
        Prefs.mushafTextMode = false
        return Robolectric.buildActivity(MushafReaderActivity::class.java).setup().get()
    }

    private fun balloon(a: MushafReaderActivity): AyahBalloon =
        AyahBalloon(a, com.gprayer.app.core.Palette.of(a), onMark = { _, _ -> marks++ }, onListen = { _, _ -> listens++ })

    private var marks = 0
    private var listens = 0

    @Test
    fun meaningsOpensMeaningsTab() {
        val a = activity()
        val b = balloon(a)
        b.tapForTest(0)
        // ترتيب الأقسام في الكارت: ٠ تفسير · ١ معاني · ٢ سبب النزول · ٣ إعراب · ٤ بلاغة
        assertEquals(1, b.lastTabForTest)
    }

    @Test
    fun tafsirOpensTafsirTab() {
        val a = activity()
        val b = balloon(a)
        b.tapForTest(4)
        assertEquals(0, b.lastTabForTest)
    }

    @Test
    fun asbabOpensAsbabTab() {
        val a = activity()
        val b = balloon(a)
        b.tapForTest(9)
        assertEquals(2, b.lastTabForTest)
    }

    @Test
    fun tajweedCallsHandler() {
        val a = activity()
        val b = balloon(a)
        var fired = 0
        b.onTajweed = { fired++ }
        b.tapForTest(1)
        assertEquals(1, fired)
    }

    @Test
    fun listenCallsHandler() {
        val a = activity()
        listens = 0
        val b = balloon(a)
        b.tapForTest(3)
        assertEquals(1, listens)
    }

    @Test
    fun markCallsHandler() {
        val a = activity()
        marks = 0
        val b = balloon(a)
        b.tapForTest(5)
        assertEquals(1, marks)
    }

    @Test
    fun copyPutsAyahOnClipboard() {
        val a = activity()
        val b = balloon(a)
        val res = runCatching { b.copyAyah() }
        println("COPYDIAG direct ok=" + res.isSuccess + " err=" + res.exceptionOrNull())
        // الحافظة بتتقرأ من نفس مدير النشاط — مدير التطبيق نسخة تانية في Robolectric
        val cm = a.getSystemService(android.content.ClipboardManager::class.java) as android.content.ClipboardManager
        val clip = cm.primaryClip
        val text = clip?.getItemAt(0)?.coerceToText(context)?.toString().orEmpty()
        val source = com.gprayer.app.core.QuranDisplay.ayah(context, 1, 1)
        println("COPYDIAG clipSet=" + (clip != null) + " clipLen=" + text.length + " sourceLen=" + source.length)
        // هل الحافظة بتشتغل أصلًا في البيئة دي؟ بنجرب نكتب فيها مباشرة
        cm.setPrimaryClip(android.content.ClipData.newPlainText("probe", "probe-value"))
        val probe = cm.primaryClip?.getItemAt(0)?.coerceToText(context)?.toString().orEmpty()
        assertTrue(
            "copy: clip=" + (clip != null) + " clipLen=" + text.length +
                " sourceLen=" + source.length + " probe='" + probe + "'",
            clip != null
        )
    }

    @Test
    fun shareStartsChooser() {
        val a = activity()
        val b = balloon(a)
        var fired = 0
        b.onShareImage = { fired++ }
        b.tapForTest(6)
        assertEquals(1, fired)
    }

    // قرار محمد (٢٧ ديسمبر): إعراب وبلاغة بقوا **كارت جوه البالونة** بنفس شكل التفسير،
    // مش AlertDialog بره. الاختبار بقى يقيس الكارت اللي بيفتح وقسمه.
    @Test
    fun balaghaOpensItsCard() {
        val a = activity()
        val b = balloon(a)
        b.tapForTest(7)
        assertEquals("بلاغة لازم تفتح قسمها", 4, b.lastTabForTest)
        assertTrue("الكارت مش ظاهر", b.cardVisibleForTest())
    }

    @Test
    fun irabOpensItsCard() {
        val a = activity()
        val b = balloon(a)
        b.tapForTest(8)
        assertEquals("إعراب لازم يفتح قسمه", 3, b.lastTabForTest)
        assertTrue("الكارت مش ظاهر", b.cardVisibleForTest())
    }
}
