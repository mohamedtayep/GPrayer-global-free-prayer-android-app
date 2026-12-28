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
import com.gprayer.app.ui.views.WrittenPageView
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

/**
 * SPEC: a long press on a verse selects it and brings the small bar - copy, share, mark, tafsir,
 * translation, hifz, listening - and a tap on the page puts both away.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [31])
class SelectionBarTest {

    @Test
    fun aLongPressSelectsTheVerseAndATapClearsIt() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        Prefs.init(context)
        val intent = Intent(context, QuranReaderActivity::class.java)
            .putExtra(QuranReaderActivity.EXTRA_PAGE, QuranPages.pageOf(context, 2, 1))
        val activity = Robolectric.buildActivity(QuranReaderActivity::class.java, intent).setup().get()
        shadowOf(android.os.Looper.getMainLooper()).idle()

        val page = findWritten(activity.window.decorView)
        assertNotNull("the page did not render", page)
        page!!.onAyahLongPress?.invoke(2, 3)
        shadowOf(android.os.Looper.getMainLooper()).idle()

        val root = activity.findViewById<ViewGroup>(R.id.readerRoot)
        assertNotNull("no selection bar appeared", label(root, "نسخ"))
        assertNotNull("the bar has no share", label(root, "مشاركة"))
        assertNotNull("the bar has no tafsir", label(root, "تفسير"))

        page.onPageTap?.invoke()
        shadowOf(android.os.Looper.getMainLooper()).idle()
        assertNull("the bar stayed after the tap", label(root, "نسخ"))
    }

    private fun label(root: ViewGroup, text: String): View? {
        for (i in 0 until root.childCount) {
            val child = root.getChildAt(i)
            if (child is TextView && child.text?.toString() == text) return child
            if (child is ViewGroup) label(child, text)?.let { return it }
        }
        return null
    }

    private fun findWritten(root: View): WrittenPageView? {
        if (root is WrittenPageView) return root
        if (root is ViewGroup) {
            for (i in 0 until root.childCount) findWritten(root.getChildAt(i))?.let { return it }
        }
        return null
    }
}
