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
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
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

        // SPEC: the translation is chosen from the display sheet the top bar opens.
        val display = activity.findViewById<View>(R.id.topDisplay)
            ?: throw AssertionError("the display button is not in the reader's top bar")
        display.performClick()
        shadowOf(android.os.Looper.getMainLooper()).idle()
        activity.showTranslationPicker()
        shadowOf(android.os.Looper.getMainLooper()).idle()

        val dialog = ShadowAlertDialog.getLatestAlertDialog()
            ?: throw AssertionError("the language list did not open")
        val languages = TranslationRepository.index(context)
        // العدد مش ثابت في الكود: بيتحدد من فهرس الترجمات المشحون، فالمهم إنه كبير
        // وفيه اللغات المتوقعة — مش رقم متجمّد بيتكسر مع كل ترجمة جديدة
        assertTrue("the list is too short to be the real index: " + languages.size, languages.size >= 20)
        val indonesian = languages.indexOfFirst { it.code == "id" }
        assertTrue("Indonesian is not in the list", indonesian >= 0)
        shadowOf(dialog).clickOnItem(indonesian)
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
