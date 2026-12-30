package com.gprayer.app

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.gprayer.app.core.AdhkarCounts
import com.gprayer.app.core.Prefs
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** SPEC: a remembrance's count survives leaving the chapter — it is stored, not held in memory. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33])
class AdhkarCountsTest {

    @Test
    fun aCountIsStillThereAfterTheScreenIsGone() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        Prefs.init(context)
        AdhkarCounts.clearChapter(context, 25)

        AdhkarCounts.set(context, 25, "سبحان الله وبحمده", 3)
        assertEquals(3, AdhkarCounts.get(context, 25, "سبحان الله وبحمده"))

        // A different chapter, and a different dhikr, keep their own counts.
        assertEquals(0, AdhkarCounts.get(context, 26, "سبحان الله وبحمده"))
        assertEquals(0, AdhkarCounts.get(context, 25, "لا إله إلا الله"))

        AdhkarCounts.clearChapter(context, 25)
        assertEquals(0, AdhkarCounts.get(context, 25, "سبحان الله وبحمده"))
    }
}
