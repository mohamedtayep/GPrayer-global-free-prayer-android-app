package com.gprayer.app

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.gprayer.app.core.Prefs
import com.gprayer.app.core.TafsirPack
import com.gprayer.app.core.TafsirSources
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * SPEC: the commentary is chosen in the sheet. Only what is actually on the device may be
 * chosen, and the bundled commentary must still open after a choice.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33])
class TafsirPickerTest {

    private fun context(): Context {
        val context = ApplicationProvider.getApplicationContext<Context>()
        Prefs.init(context)
        return context
    }

    @Test
    fun onlyBundledSourcesAreOffered() {
        val context = context()
        val available = TafsirSources.available()
        assertTrue("no commentary is bundled", available.isNotEmpty())
        assertTrue("an unbundled commentary was offered as available", available.all { it.available })
        assertNotNull("the current commentary is missing", TafsirSources.current(context))
    }

    @Test
    fun aChoiceSticksAndTheCommentaryStillOpens() {
        val context = context()
        val first = TafsirSources.available().first()
        TafsirSources.select(context, first.key)
        assertEquals(first.key, TafsirSources.current(context).key)
        assertEquals(first.key, Prefs.tafsirSource)

        // Choosing something that is not on the device must change nothing.
        TafsirSources.select(context, "ibn-kathir")
        assertEquals(first.key, TafsirSources.current(context).key)

        val tafsir = TafsirPack.tafsir(context, 1, 1)
        assertTrue("the bundled commentary returned nothing", !tafsir.isNullOrBlank())
    }
}
