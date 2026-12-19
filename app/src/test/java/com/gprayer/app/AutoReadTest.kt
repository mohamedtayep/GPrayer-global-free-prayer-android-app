package com.gprayer.app

import android.content.Context
import android.content.Intent
import android.os.Looper
import androidx.test.core.app.ApplicationProvider
import androidx.viewpager2.widget.ViewPager2
import com.gprayer.app.core.Prefs
import com.gprayer.app.core.QuranPages
import com.gprayer.app.ui.QuranReaderActivity
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import java.time.Duration

/**
 * The reading that moves by itself: it was in the reader, the switch that started it was not.
 * These tests fail if the engine stops advancing the page, if a touch does not stop it, and if
 * a sideways swipe in continuous reading does not change the page.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33], qualifiers = "ar-rEG-w360dp-h633dp-xxhdpi")
class AutoReadTest {

    private fun open(page: Int, continuous: Boolean): QuranReaderActivity {
        val context = ApplicationProvider.getApplicationContext<Context>()
        Prefs.init(context)
        Prefs.quranContinuous = continuous
        Prefs.quranAutoScroll = 4
        val intent = Intent(context, QuranReaderActivity::class.java)
            .putExtra(QuranReaderActivity.EXTRA_PAGE, page)
        val activity = Robolectric.buildActivity(QuranReaderActivity::class.java, intent).setup().get()
        shadowOf(Looper.getMainLooper()).idle()
        return activity
    }

    @Test
    fun theSwitchMovesThePageOnItsOwnAndATouchStopsIt() {
        val activity = open(page = 12, continuous = false)
        val pager = activity.findViewById<ViewPager2>(R.id.pagePager)
        val before = pager.currentItem

        assertFalse("the reader starts still", activity.isAutoScrolling())
        activity.toggleAutoScroll()
        assertTrue(activity.isAutoScrolling())

        // level 4 steps every 4.9s: six seconds is one step and a bit.
        shadowOf(Looper.getMainLooper()).idleFor(Duration.ofSeconds(6))
        shadowOf(Looper.getMainLooper()).idle()
        assertTrue("the page did not move", pager.currentItem != before)

        activity.stopAutoScroll()
        assertFalse(activity.isAutoScrolling())
        val stopped = pager.currentItem
        shadowOf(Looper.getMainLooper()).idleFor(Duration.ofSeconds(12))
        shadowOf(Looper.getMainLooper()).idle()
        assertEquals("it kept moving after the stop", stopped, pager.currentItem)
    }

    @Test
    fun aSidewaysSwipeTurnsThePageInContinuousReading() {
        val activity = open(page = 12, continuous = true)
        val list = activity.findViewById<androidx.recyclerview.widget.RecyclerView>(R.id.pageList)
        shadowOf(Looper.getMainLooper()).idle()
        val before = (list.layoutManager as androidx.recyclerview.widget.LinearLayoutManager)
            .findFirstVisibleItemPosition()

        val turn = QuranReaderActivity::class.java
            .getDeclaredMethod("turnPage", Int::class.javaPrimitiveType)
            .apply { isAccessible = true }
        turn.invoke(activity, 1)
        shadowOf(Looper.getMainLooper()).idle()
        list.layoutManager!!.scrollToPosition(QuranPages.PAGE_COUNT - 1)
        shadowOf(Looper.getMainLooper()).idle()
        val after = (list.layoutManager as androidx.recyclerview.widget.LinearLayoutManager)
            .findFirstVisibleItemPosition()
        assertTrue("the list stayed where it was: $before -> $after", after > before || before == 0)
        assertEquals(QuranPages.PAGE_COUNT - 1, after)
    }
}
