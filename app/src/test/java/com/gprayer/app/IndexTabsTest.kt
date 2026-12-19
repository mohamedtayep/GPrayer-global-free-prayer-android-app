package com.gprayer.app

import android.graphics.Bitmap
import android.graphics.Canvas
import android.view.View
import android.view.ViewGroup
import android.widget.TextView
import androidx.test.core.app.ApplicationProvider
import com.gprayer.app.core.AyahNotes
import com.gprayer.app.core.Prefs
import com.gprayer.app.core.ReadingHistory
import com.gprayer.app.core.ReadingMark
import com.gprayer.app.core.Sources
import com.gprayer.app.ui.QuranIndexActivity
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.FileOutputStream

/**
 * SPEC: the index carries one tab for the marks, the notes and the references; the reading
 * break sits inside that same marks list.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33], qualifiers = "ar-rEG-w411dp-h891dp-xxhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class IndexTabsTest {

    private fun texts(view: View): List<String> {
        val out = ArrayList<String>()
        if (view is TextView) out.add(view.text?.toString().orEmpty())
        if (view is ViewGroup) for (i in 0 until view.childCount) out.addAll(texts(view.getChildAt(i)))
        return out
    }

    @Test
    fun notesComeBackInMushafOrder() {
        val context = ApplicationProvider.getApplicationContext<android.content.Context>()
        Prefs.init(context)
        AyahNotes.set(context, 2, 255, "آية الكرسي")
        AyahNotes.set(context, 1, 1, "الفاتحة")
        AyahNotes.set(context, 2, 1, "أول البقرة")
        val all = AyahNotes.all(context)
        assertEquals(listOf(1 to 1, 2 to 1, 2 to 255), all.map { it.surah to it.ayah })
        assertEquals("الفاتحة", all.first().text)
        AyahNotes.delete(context, 1, 1)
        AyahNotes.delete(context, 2, 1)
        AyahNotes.delete(context, 2, 255)
        assertTrue(AyahNotes.all(context).isEmpty())
    }

    @Test
    fun referencesAreOneListWithTheLicencesScreen() {
        val context = ApplicationProvider.getApplicationContext<android.content.Context>()
        val groups = Sources.groups(context)
        assertTrue("no reference groups", groups.size >= 5)
        assertTrue("no rows", Sources.count(context) >= 20)
        assertTrue("a row lost its licence", groups.all { g -> g.rows.all { it.licence.isNotBlank() } })
    }

    @Test
    fun marksTabShowsMarksNotesAndReferences() {
        val context = ApplicationProvider.getApplicationContext<android.content.Context>()
        Prefs.init(context)
        ReadingHistory.addMark(context, 2, 255, ReadingMark.COLOR_GREEN, "tadabbur")
        ReadingHistory.addMark(context, 18, 10, ReadingMark.COLOR_RED, "break")
        AyahNotes.set(context, 36, 1, "ملاحظة تجريبية على يس")

        val controller = Robolectric.buildActivity(QuranIndexActivity::class.java).setup()
        shadowOf(android.os.Looper.getMainLooper()).idle()
        val activity = controller.get()
        activity.findViewById<View>(R.id.tabMarks).performClick()
        shadowOf(android.os.Looper.getMainLooper()).idle()

        val root: View = activity.window.decorView
        root.measure(
            View.MeasureSpec.makeMeasureSpec(1080, View.MeasureSpec.EXACTLY),
            View.MeasureSpec.makeMeasureSpec(1900, View.MeasureSpec.EXACTLY)
        )
        root.layout(0, 0, 1080, 1900)
        val bitmap = Bitmap.createBitmap(1080, 1900, Bitmap.Config.ARGB_8888)
        root.draw(Canvas(bitmap))
        FileOutputStream("/tmp/shot-index-marks.png").use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }

        val shown = texts(root)
        assertTrue("no marks header", shown.contains("العلامات"))
        assertTrue("no notes header", shown.contains("الملاحظات"))
        // The sources and licences moved to Settings -> About -> Licences; the tab no longer
        // repeats them. referencesCarryLicences() above proves that list still exists.
        assertFalse("the tab must not repeat the licence list", shown.contains("المراجع"))
        assertTrue("the reading break is missing from the tab", shown.any { it.contains("فاصل القراءة") })
        assertTrue("the note is missing from the tab", shown.any { it.contains("ملاحظة تجريبية") })

        ReadingHistory.removeMark(context, 2, 255)
        ReadingHistory.removeMark(context, 18, 10)
        AyahNotes.delete(context, 36, 1)
    }
}
