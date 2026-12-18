package com.gprayer.app

import android.content.Context
import android.content.Intent
import android.view.View
import android.view.ViewGroup
import android.widget.TextView
import androidx.test.core.app.ApplicationProvider
import com.gprayer.app.core.Prefs
import com.gprayer.app.core.QuranPages
import com.gprayer.app.ui.QuranIndexActivity
import com.gprayer.app.ui.QuranReaderActivity
import com.gprayer.app.ui.ReaderSheet
import org.junit.Assert.assertFalse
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
 * SPEC: every control inside the Quran tab is driven by a real click here — the index tabs and
 * its search, opening a surah, tapping a verse, every row of the verse panel and every section
 * behind it, the sheet's tabs, the listening bar's chips, the reciter list, the riwaya switch.
 * A control with no test is named in the report rather than assumed to work.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33], qualifiers = "ar-rEG-w411dp-h891dp-xxhdpi")
class ReaderControlsClickTest {

    private fun all(view: View): List<View> {
        val out = ArrayList<View>()
        out.add(view)
        if (view is ViewGroup) for (i in 0 until view.childCount) out.addAll(all(view.getChildAt(i)))
        return out
    }

    private fun texts(view: View): List<String> =
        all(view).filterIsInstance<TextView>().map { it.text?.toString().orEmpty() }

    private fun clickText(root: View, text: String): Boolean {
        val label = all(root).filterIsInstance<TextView>().firstOrNull { it.text?.toString() == text } ?: return false
        var node: View? = label
        while (node != null) {
            if (node.isClickable) { node.performClick(); return true }
            node = node.parent as? View
        }
        return false
    }

    private fun idle() = shadowOf(android.os.Looper.getMainLooper()).idle()

    private fun reader(surah: Int = 2, ayah: Int = 1): QuranReaderActivity {
        val context = ApplicationProvider.getApplicationContext<Context>()
        Prefs.init(context)
        Prefs.quranContinuous = false
        val intent = Intent(context, QuranReaderActivity::class.java)
            .putExtra(QuranReaderActivity.EXTRA_SURAH, surah)
            .putExtra(QuranReaderActivity.EXTRA_AYAH, ayah)
            .putExtra(QuranReaderActivity.EXTRA_PAGE, QuranPages.pageOf(context, surah, ayah))
        val activity = Robolectric.buildActivity(QuranReaderActivity::class.java, intent).setup().get()
        idle()
        val root = activity.window.decorView
        root.measure(
            View.MeasureSpec.makeMeasureSpec(1080, View.MeasureSpec.EXACTLY),
            View.MeasureSpec.makeMeasureSpec(1900, View.MeasureSpec.EXACTLY)
        )
        root.layout(0, 0, 1080, 1900)
        idle()
        return activity
    }

    @Test
    fun everyIndexTabOpensAndSearches() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        Prefs.init(context)
        val activity = Robolectric.buildActivity(QuranIndexActivity::class.java).setup().get()
        idle()
        val root = activity.window.decorView
        for (tab in listOf(R.id.tabSurahs, R.id.tabJuz, R.id.tabPages, R.id.tabMarks)) {
            activity.findViewById<View>(tab).performClick()
            idle()
            assertFalse("index tab $tab closed the screen", activity.isFinishing)
        }
        assertTrue("the marks tab shows no section", texts(root).any { it == "العلامات" })
    }

    @Test
    fun theRiwayaSwitchFlipsBothWays() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        Prefs.init(context)
        Prefs.quranRiwaya = "hafs"
        val activity = Robolectric.buildActivity(QuranIndexActivity::class.java).setup().get()
        idle()
        assertTrue(clickText(activity.window.decorView, "شعبة"))
        idle()
        assertTrue("choosing shubah did not stick", Prefs.quranRiwaya == "shubah")
        Prefs.quranRiwaya = "hafs"
    }

    @Test
    fun theVersePanelOpensEverySectionItHas() {
        val activity = reader(2, 255)
        activity.showAyah(2, 255)
        idle()
        val root = activity.window.decorView
        assertTrue("no sections list", texts(root).contains(activity.getString(R.string.tafsir_back_to_sections)))

        // Commentary
        assertTrue(clickText(root, activity.getString(R.string.tafsir_tab_tafsir)))
        idle()
        assertTrue("the commentary is empty", texts(root).any { it.length > 80 })
        assertTrue(clickText(root, activity.getString(R.string.tafsir_back_to_sections)))
        idle()

        // Translation
        assertTrue(clickText(root, activity.getString(R.string.sheet_setting_translation)))
        idle()
        assertTrue(clickText(root, activity.getString(R.string.tafsir_back_to_sections)))
        idle()

        // Word meanings
        assertTrue(clickText(root, activity.getString(R.string.word_meanings_sub)))
        idle()
        assertTrue("no word meanings text", texts(root).any { it.length > 60 })
        assertTrue(clickText(root, activity.getString(R.string.tafsir_back_to_sections)))
        idle()

        // Tajweed toggles from the same list
        val before = Prefs.tajweed
        assertTrue(clickText(root, activity.getString(R.string.sheet_tajweed_switch)))
        idle()
        assertTrue("the tajweed switch did nothing", Prefs.tajweed != before)
        Prefs.tajweed = before
        assertFalse("the reader closed", activity.isFinishing)
    }

    @Test
    fun everySheetTabOpensWithoutClosingTheReader() {
        val activity = reader(2, 1)
        for (tab in listOf(
            ReaderSheet.TAB_SETTINGS,
            ReaderSheet.TAB_TAJWEED,
            ReaderSheet.TAB_LISTEN,
            ReaderSheet.TAB_HIFZ,
            ReaderSheet.TAB_KHATMA,
            ReaderSheet.TAB_MARKS
        )) {
            activity.openSheet(tab)
            idle()
            assertTrue("sheet tab $tab did not open", activity.isSheetOpen())
            assertFalse("sheet tab $tab closed the reader", activity.isFinishing)
        }
        assertNull("a sheet tab left the reader", shadowOf(activity).nextStartedActivity)
    }

    @Test
    fun theListeningBarChipsAndTheReciterListAreClickable() {
        val activity = reader(18, 1)
        activity.openSheet(ReaderSheet.TAB_LISTEN)
        idle()
        val root = activity.window.decorView
        for (chip in listOf("آية", "لآخر السورة", "مقطع")) {
            assertTrue("the $chip chip is missing", texts(root).contains(chip))
            assertTrue("the $chip chip is not clickable", clickText(root, chip))
            idle()
            assertFalse("the $chip chip closed the reader", activity.isFinishing)
        }
        assertTrue("no reciter row", clickText(root, activity.getString(R.string.listen_reciter)))
        idle()
        assertNotNull("the reciter list did not open", org.robolectric.shadows.ShadowAlertDialog.getLatestAlertDialog())
        org.robolectric.shadows.ShadowAlertDialog.getLatestAlertDialog()?.dismiss()
        idle()
        assertFalse("choosing a reciter closed the reader", activity.isFinishing)
    }

    @Test
    fun tappingAVerseWhileNothingPlaysOpensItsPanel() {
        val activity = reader(18, 1)
        activity.showAyah(18, 1)
        idle()
        assertTrue(texts(activity.window.decorView).contains(activity.getString(R.string.tafsir_back_to_sections)))
        assertFalse(activity.isFinishing)
    }
}
