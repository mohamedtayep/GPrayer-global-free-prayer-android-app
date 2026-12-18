package com.gprayer.app

import android.os.Looper
import android.view.View
import android.view.ViewGroup
import android.widget.EditText
import android.widget.ListView
import androidx.test.core.app.ApplicationProvider
import com.gprayer.app.core.Prefs
import com.gprayer.app.ui.QuranIndexActivity
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

/**
 * SPEC: wave 1 — the index is searched by name and by number from the same screen, and a
 * search that matches nothing shows nothing instead of the whole list.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33], qualifiers = "ar-rEG-w411dp-h891dp-xxhdpi")
class IndexSearchTest {

    private fun find(root: View, type: Class<out View>): View? {
        if (type.isInstance(root)) return root
        if (root is ViewGroup) for (i in 0 until root.childCount) find(root.getChildAt(i), type)?.let { return it }
        return null
    }

    private fun open(): Pair<QuranIndexActivity, ListView> {
        Prefs.init(ApplicationProvider.getApplicationContext())
        val controller = Robolectric.buildActivity(QuranIndexActivity::class.java).setup()
        shadowOf(Looper.getMainLooper()).idle()
        val activity = controller.get()
        val root: View = activity.window.decorView
        root.measure(
            View.MeasureSpec.makeMeasureSpec(1080, View.MeasureSpec.EXACTLY),
            View.MeasureSpec.makeMeasureSpec(1900, View.MeasureSpec.EXACTLY)
        )
        root.layout(0, 0, 1080, 1900)
        val list = find(root, ListView::class.java) as ListView
        return activity to list
    }

    @Test
    fun searchingByNameAndNumberFindsTheSurah() {
        val (activity, list) = open()
        val search = find(activity.window.decorView, EditText::class.java) as EditText

        search.setText("البقرة")
        shadowOf(Looper.getMainLooper()).idle()
        assertEquals("by name", 1, list.adapter.count)

        search.setText("٢")
        shadowOf(Looper.getMainLooper()).idle()
        assertEquals("by arabic-indic number", 1, list.adapter.count)

        search.setText("2")
        shadowOf(Looper.getMainLooper()).idle()
        assertEquals("by latin number", 1, list.adapter.count)

        search.setText("ككك")
        shadowOf(Looper.getMainLooper()).idle()
        assertEquals("no match shows nothing", 0, list.adapter.count)

        search.setText("")
        shadowOf(Looper.getMainLooper()).idle()
        assertTrue("empty search returns the full index", list.adapter.count > 20)
    }
}
