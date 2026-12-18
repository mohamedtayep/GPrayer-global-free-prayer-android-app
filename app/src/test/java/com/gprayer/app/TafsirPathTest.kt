package com.gprayer.app

import android.content.Context
import android.os.Looper
import android.view.View
import android.view.ViewGroup
import android.widget.TextView
import androidx.test.core.app.ApplicationProvider
import com.gprayer.app.core.Prefs
import com.gprayer.app.core.TafsirPack
import com.gprayer.app.ui.QuranReaderActivity
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

/**
 * SPEC: the commentary opens from the verse itself. This walks the real path — the reader's
 * own showAyah — and checks the text of the verse actually reaches the screen, and that the
 * occasion of revelation appears only where the pack carries one.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33], qualifiers = "ar-rEG-w411dp-h891dp-xxhdpi")
class TafsirPathTest {

    private val context: Context get() = ApplicationProvider.getApplicationContext()

    private fun texts(view: View): List<String> {
        val out = ArrayList<String>()
        if (view is TextView) out.add(view.text?.toString().orEmpty())
        if (view is ViewGroup) for (i in 0 until view.childCount) out.addAll(texts(view.getChildAt(i)))
        return out
    }

    private fun open(surah: Int, ayah: Int): List<String> {
        Prefs.init(context)
        val controller = Robolectric.buildActivity(QuranReaderActivity::class.java).setup()
        shadowOf(Looper.getMainLooper()).idle()
        val activity = controller.get()
        activity.showAyah(surah, ayah)
        shadowOf(Looper.getMainLooper()).idle()
        return texts(activity.window.decorView)
    }

    @Test
    fun theCommentaryOfTheVerseIsOnScreen() {
        val expected = TafsirPack.tafsir(context, 1, 1)
        assertTrue("the pack has no commentary for 1:1", !expected.isNullOrBlank())
        val shown = open(1, 1)
        assertTrue(
            "commentary not shown; first lines: ${shown.take(8)}",
            shown.any { it.contains(expected!!.take(24)) }
        )
    }

    @Test
    fun theOccasionAppearsOnlyWhereThePackHasOne() {
        val withAsbab = (1..114).firstNotNullOfOrNull { s ->
            (1..20).firstNotNullOfOrNull { a -> if (TafsirPack.hasAsbab(context, s, a)) s to a else null }
        }
        assertTrue("no verse with an occasion in the pack", withAsbab != null)
        val (s, a) = withAsbab!!
        val occasion = TafsirPack.asbab(context, s, a)!!
        val shown = open(s, a)
        assertTrue("occasion of $s:$a not shown", shown.any { it.contains(occasion.take(20)) })

        val without = (1..114).firstNotNullOfOrNull { ss ->
            (1..5).firstNotNullOfOrNull { aa -> if (!TafsirPack.hasAsbab(context, ss, aa)) ss to aa else null }
        }!!
        val plain = open(without.first, without.second)
        assertTrue("a verse without an occasion still shows one", plain.none { it.contains("سبب النزول") })
    }
}
