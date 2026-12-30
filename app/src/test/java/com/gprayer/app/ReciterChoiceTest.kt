package com.gprayer.app

import android.content.Context
import android.content.Intent
import android.view.View
import android.view.ViewGroup
import android.widget.TextView
import androidx.test.core.app.ApplicationProvider
import com.gprayer.app.core.Prefs
import com.gprayer.app.core.QuranAudio
import com.gprayer.app.core.QuranPages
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
 * SPEC: choosing a reciter keeps the reader where it is. The reader used to leave for the
 * surah index, which reads to the user as "the app threw me out of the page".
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33], qualifiers = "ar-rEG-w411dp-h891dp-xxhdpi")
class ReciterChoiceTest {

    private fun allViews(view: View): List<View> {
        val out = ArrayList<View>()
        out.add(view)
        if (view is ViewGroup) for (i in 0 until view.childCount) out.addAll(allViews(view.getChildAt(i)))
        return out
    }

    private fun reader(): QuranReaderActivity {
        val context = ApplicationProvider.getApplicationContext<Context>()
        Prefs.init(context)
        Prefs.quranContinuous = false
        val intent = Intent(context, QuranReaderActivity::class.java)
            .putExtra(QuranReaderActivity.EXTRA_SURAH, 2)
            .putExtra(QuranReaderActivity.EXTRA_AYAH, 1)
            .putExtra(QuranReaderActivity.EXTRA_PAGE, QuranPages.pageOf(context, 2, 1))
        val controller = Robolectric.buildActivity(QuranReaderActivity::class.java, intent).setup()
        shadowOf(android.os.Looper.getMainLooper()).idle()
        return controller.get()
    }

    @Test
    fun choosingAReciterStaysInTheReader() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val activity = reader()
        val reciters = QuranAudio.reciters(activity)
        assertTrue("no reciters are bundled", reciters.size > 1)

        activity.openPanel()
        shadowOf(android.os.Looper.getMainLooper()).idle()

        // السطر بيعرض «اختيار القارئ · اسم القارئ» — مش نص واحد ثابت
        val reciterRow = allViews(activity.window.decorView).filterIsInstance<TextView>()
            .firstOrNull { it.text?.toString()?.startsWith("اختيار القارئ") == true }
            ?: throw AssertionError("no reciter row in the drawer")
        var node: View? = reciterRow
        while (node != null && !node.isClickable) node = node.parent as? View
        (node ?: reciterRow).performClick()
        shadowOf(android.os.Looper.getMainLooper()).idle()

        // القائمة المنسدلة جوه الدرج: صف لكل قارئ، والدوس على أي صف يختاره
        val target = reciters.size - 1
        val targetRow = allViews(activity.window.decorView).filterIsInstance<TextView>()
            .firstOrNull { it.text?.toString()?.contains(reciters[target].arabic) == true }
            ?: throw AssertionError("the reciter list did not open")
        targetRow.performClick()
        shadowOf(android.os.Looper.getMainLooper()).idle()

        assertEquals("the choice was not saved", reciters[target].code, Prefs.quranReciter)
        assertFalse("the reader closed itself after choosing a reciter", activity.isFinishing)
        assertNull(
            "the reader left for another screen: ${shadowOf(activity).nextStartedActivity}",
            shadowOf(activity).nextStartedActivity
        )
        assertTrue("the reader lost its page", activity.currentVerse().first == 2)
    }
}
