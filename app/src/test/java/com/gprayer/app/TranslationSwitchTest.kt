package com.gprayer.app

import android.content.Context
import android.content.Intent
import android.view.View
import android.view.ViewGroup
import android.widget.TextView
import androidx.test.core.app.ApplicationProvider
import com.gprayer.app.core.Prefs
import com.gprayer.app.core.QuranPages
import com.gprayer.app.core.TranslationRepository
import com.gprayer.app.ui.QuranReaderActivity
import com.gprayer.app.ui.ReaderSheet
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowAlertDialog

/**
 * SPEC: the language is switched from the reader, and the reader stays exactly where it is.
 * The list offers every language; choosing one that ships inside the app applies it at once.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33], qualifiers = "ar-rEG-w411dp-h891dp-xxhdpi")
class TranslationSwitchTest {

    private fun views(view: View): List<View> {
        val out = ArrayList<View>()
        out.add(view)
        if (view is ViewGroup) for (i in 0 until view.childCount) out.addAll(views(view.getChildAt(i)))
        return out
    }

    private fun tagIn(view: android.view.View, tag: String): android.view.View? {
        if (view.tag == tag) return view
        if (view is android.view.ViewGroup) {
            for (i in 0 until view.childCount) tagIn(view.getChildAt(i), tag)?.let { return it }
        }
        return null
    }

    @Before
    fun freshSettings() {
        TestState.reset(androidx.test.core.app.ApplicationProvider.getApplicationContext())
    }

    @Test
    fun switchingLanguageKeepsTheReaderOpen() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        Prefs.init(context)
        Prefs.quranContinuous = false
        TranslationRepository.select(context, "en")

        val intent = Intent(context, QuranReaderActivity::class.java)
            .putExtra(QuranReaderActivity.EXTRA_SURAH, 2)
            .putExtra(QuranReaderActivity.EXTRA_AYAH, 1)
            .putExtra(QuranReaderActivity.EXTRA_PAGE, QuranPages.pageOf(context, 2, 1))
        val activity = Robolectric.buildActivity(QuranReaderActivity::class.java, intent).setup().get()
        shadowOf(android.os.Looper.getMainLooper()).idle()

        // SPEC: the globe in the reader's top bar is the one translation door. The sheet's
        // settings tab holds reading settings only, so the row that used to sit there is gone.
        val globe = activity.findViewById<View>(R.id.topGlobe)
            ?: throw AssertionError("the globe is not in the reader's top bar")
        globe.performClick()
        shadowOf(android.os.Looper.getMainLooper()).idle()

        // The list is the reader's own dialog, not a platform AlertDialog: it carries the three
        // ways to read and a row per language, with the download's own progress on it.
        val dialog = org.robolectric.shadows.ShadowDialog.getLatestDialog()
            ?: throw AssertionError("the language list did not open")
        val languages = TranslationRepository.index(context)
        assertEquals("the list must offer every language", 22, languages.size)
        val indonesian = languages.indexOfFirst { it.code == "id" }
        assertTrue("Indonesian is not in the list", indonesian >= 0)
        val row = tagIn(dialog.window!!.decorView, "lang_id")
            ?: throw AssertionError("Indonesian has no row in the list")
        row.performClick()
        shadowOf(android.os.Looper.getMainLooper()).idle()

        assertEquals("the language was not applied", "id", TranslationRepository.current(context)?.code)
        assertTrue("translation was not switched on", Prefs.translationOn)
        assertFalse("the reader closed after switching language", activity.isFinishing)
        assertNull(
            "the reader left the page: ${shadowOf(activity).nextStartedActivity}",
            shadowOf(activity).nextStartedActivity
        )
        TranslationRepository.select(context, "en")
    }
}
