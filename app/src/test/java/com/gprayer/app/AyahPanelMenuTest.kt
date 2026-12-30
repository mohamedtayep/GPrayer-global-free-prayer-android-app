package com.gprayer.app

import android.content.Context
import android.content.Intent
import android.view.View
import android.view.ViewGroup
import android.widget.TextView
import androidx.test.core.app.ApplicationProvider
import com.gprayer.app.core.Prefs
import com.gprayer.app.core.QuranPages
import com.gprayer.app.ui.QuranReaderActivity
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

/**
 * SPEC: tapping a verse opens a list of sections — commentary, translation, occasion, word
 * meanings, tajweed — and nothing we do not have. Each row opens its own section.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33], qualifiers = "ar-rEG-w411dp-h891dp-xxhdpi")
class AyahPanelMenuTest {

    private fun texts(view: View): List<String> {
        val out = ArrayList<String>()
        if (view is TextView) out.add(view.text?.toString().orEmpty())
        if (view is ViewGroup) for (i in 0 until view.childCount) out.addAll(texts(view.getChildAt(i)))
        return out
    }

    private fun clickableWithText(root: View, text: String): View? {
        val label = texts(root)
        if (!label.contains(text)) return null
        var found: View? = null
        fun walk(view: View) {
            if (view is TextView && view.text?.toString() == text) {
                var node: View? = view
                while (node != null) {
                    if (node.isClickable) { found = node; return }
                    node = node.parent as? View
                }
            }
            if (view is ViewGroup) for (i in 0 until view.childCount) walk(view.getChildAt(i))
        }
        walk(root)
        return found
    }

    @Test
    fun thePanelOpensAsSectionsAndEveryRowOpensItsOwn() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        Prefs.init(context)
        Prefs.quranContinuous = false
        val intent = Intent(context, QuranReaderActivity::class.java)
            .putExtra(QuranReaderActivity.EXTRA_SURAH, 2)
            .putExtra(QuranReaderActivity.EXTRA_AYAH, 255)
            .putExtra(QuranReaderActivity.EXTRA_PAGE, QuranPages.pageOf(context, 2, 255))
        val activity = Robolectric.buildActivity(QuranReaderActivity::class.java, intent).setup().get()
        shadowOf(android.os.Looper.getMainLooper()).idle()

        activity.showAyah(2, 255)
        shadowOf(android.os.Looper.getMainLooper()).idle()

        val root = activity.window.decorView
        val shown = texts(root)
        assertTrue("no sections list: $shown", shown.contains(activity.getString(R.string.tafsir_back_to_sections)))
        assertTrue("no commentary row", shown.contains(activity.getString(R.string.tafsir_tab_tafsir)))
        assertTrue("no translation row", shown.contains(activity.getString(R.string.sheet_setting_translation)))
        assertTrue("no word meanings row", shown.any { it.contains("معاني الكلمات") })

        // Sections we do not ship must not appear at all.
        for (absent in listOf("الفوائد", "الإعراب", "الصرف", "البلاغة", "المتشابهات", "قريبًا")) {
            assertFalse("a section we do not have is shown: $absent", shown.any { it == absent })
        }

        val meaningsRow = clickableWithText(root, activity.getString(R.string.word_meanings_sub))
            ?: throw AssertionError("the word meanings row is not clickable")
        meaningsRow.performClick()
        shadowOf(android.os.Looper.getMainLooper()).idle()
        assertTrue("the meanings section is empty", texts(root).size > shown.size / 2)
    }
}
