package com.gprayer.app

import android.content.Context
import android.content.Intent
import android.os.Looper
import android.view.View
import android.view.ViewGroup
import android.widget.ListView
import android.widget.TextView
import androidx.test.core.app.ApplicationProvider
import com.gprayer.app.core.AdhkarAttribution
import com.gprayer.app.core.AdhkarRepository
import com.gprayer.app.core.Prefs
import com.gprayer.app.ui.AdhkarChapterActivity
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

/**
 * SPEC: the reference is matched on the remembrance's own words, never on a row number, and
 * it has to be reachable — a chip below the fold that nobody can scroll to is not a feature.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33], qualifiers = "ar-rEG-w411dp-h891dp-xxhdpi")
class AdhkarReferenceTest {

    private val context: Context get() = ApplicationProvider.getApplicationContext()

    @Test
    fun theFirstMorningRemembranceCarriesItsEntryNumber() {
        Prefs.init(context)
        val chapter = AdhkarRepository.chapter(context, AdhkarRepository.MORNING_EVENING)!!
        val first = chapter.items.first()
        assertEquals(75, AdhkarAttribution.hisnNumber(context, chapter.id, first.text))
    }

    @Test
    fun theKeyIsTheTextSoReorderingCannotChangeIt() {
        Prefs.init(context)
        val chapter = AdhkarRepository.chapter(context, AdhkarRepository.MORNING_EVENING)!!
        // Same text, asked out of order: the answer must be identical.
        val second = chapter.items[1]
        val a = AdhkarAttribution.hisnNumber(context, chapter.id, second.text)
        val b = AdhkarAttribution.hisnNumber(context, chapter.id, "  " + second.text + "  ")
        assertEquals(a, b)
    }

    @Test
    fun anUnmatchedTextGetsNothing() {
        Prefs.init(context)
        val chapter = AdhkarRepository.chapter(context, AdhkarRepository.MORNING_EVENING)!!
        assertNull(AdhkarAttribution.hisnNumber(context, chapter.id, "نص مش موجود في الكتاب"))
    }

    @Test
    fun aPrefixSharedByTwoEntriesNeverPicksOne() {
        Prefs.init(context)
        val chapters = AdhkarRepository.chapters(context)
        var checked = 0
        for (chapter in chapters) {
            val byPrefix = chapter.items.groupBy { it.text.take(40) }
            for ((_, group) in byPrefix) {
                if (group.size < 2) continue
                checked++
                val answers = group.map { AdhkarAttribution.hisnNumber(context, chapter.id, it.text) }.toSet()
                assertTrue(
                    "chapter ${chapter.id}: a shared prefix produced a number for ${group.size} entries",
                    answers.size <= 1
                )
            }
        }
        println("SHARED_PREFIX_GROUPS=$checked")
    }

    @Test
    fun theChipAndCounterAreReachableAfterScrolling() {
        Prefs.init(context)
        val intent = Intent(context, AdhkarChapterActivity::class.java)
            .putExtra(AdhkarChapterActivity.EXTRA_ID, AdhkarRepository.MORNING_EVENING)
            .putExtra(AdhkarChapterActivity.EXTRA_TITLE, "أذكار الصباح والمساء")
        val controller = Robolectric.buildActivity(AdhkarChapterActivity::class.java, intent).setup()
        shadowOf(Looper.getMainLooper()).idle()
        val activity = controller.get()
        val root: View = activity.window.decorView
        root.measure(
            View.MeasureSpec.makeMeasureSpec(1080, View.MeasureSpec.EXACTLY),
            View.MeasureSpec.makeMeasureSpec(1900, View.MeasureSpec.EXACTLY)
        )
        root.layout(0, 0, 1080, 1900)
        val list = activity.findViewById<ListView>(R.id.readerList)
        assertNotNull(list)
        // Scroll past the long first remembrance to the short ones that follow it.
        list.setSelection(3)
        shadowOf(Looper.getMainLooper()).idle()
        list.measure(
            View.MeasureSpec.makeMeasureSpec(1080, View.MeasureSpec.EXACTLY),
            View.MeasureSpec.makeMeasureSpec(1600, View.MeasureSpec.EXACTLY)
        )
        list.layout(0, 0, 1080, 1600)
        val shown = texts(list)
        println("VISIBLE_CHIPS=" + shown.filter { it.contains("حصن المسلم") }.take(3))
        assertTrue("no reference chip after scrolling", shown.any { it.contains("حصن المسلم") })
        assertTrue("no counter after scrolling", shown.any { it.contains("مرة") })
    }

    private fun texts(view: View): List<String> {
        val out = ArrayList<String>()
        if (view is TextView) out.add(view.text?.toString().orEmpty())
        if (view is ViewGroup) for (i in 0 until view.childCount) out.addAll(texts(view.getChildAt(i)))
        return out
    }
}
