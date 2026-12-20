package com.gprayer.app

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.gprayer.app.core.Prefs
import com.gprayer.app.core.TafsirLibrary
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** SPEC: the user's decision (20 Dec) - eleven commentaries, five of them inside the APK. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33], qualifiers = "ar-rEG-w411dp-h891dp-xxhdpi")
class TafsirLibraryTest {

    private val context: Context get() = ApplicationProvider.getApplicationContext()

    @Before
    fun clearChoice() {
        Prefs.init(context)
        Prefs.cache().edit().remove("tafsir_source").commit()
    }

    @Test
    fun theManifestListsElevenCommentariesAndFiveOfThemAreBundled() {
        val all = TafsirLibrary.list(context)
        assertEquals(11, all.size)
        assertEquals(5, all.count { it.bundled })
        assertEquals(6, all.count { !it.bundled })
        assertEquals("التفسير الميسر", all.first().name)
        assertTrue(all.all { it.name.isNotBlank() && it.author.isNotBlank() })
    }

    @Test
    fun theCommentaryOutOfTheBoxIsTheBundledMuyassar() {
        val current = TafsirLibrary.current(context)
        assertNotNull("no commentary is readable", current)
        assertEquals("muyassar", current!!.key)
        assertNotNull(TafsirLibrary.text(context, current, 1, 1))
        assertEquals(6236, TafsirLibrary.count(context, current))
    }

    @Test
    fun aCommentaryThatIsNotOnThePhoneCannotBeChosen() {
        TafsirLibrary.select(context, "tabari")
        assertEquals("muyassar", TafsirLibrary.current(context)!!.key)
    }
}
