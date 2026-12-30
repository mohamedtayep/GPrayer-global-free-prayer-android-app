package com.gprayer.app

import androidx.test.core.app.ApplicationProvider
import android.content.Context
import com.gprayer.app.core.QuranPages
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class QuranPagesTest {

    @Test
    fun loadsAndMapsPages() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        assertTrue("page data must load", QuranPages.available(context))
        assertEquals(1, QuranPages.pageOf(context, 1, 1))
        assertEquals(3, QuranPages.pageOf(context, 2, 6))
        val range = QuranPages.rangeOf(context, 3)
        println("page3 range = " + range)
        assertEquals(2 to 6, range?.first)
    }
}
