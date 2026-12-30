package com.gprayer.app

import com.gprayer.app.core.Prefs
import com.gprayer.app.core.QuranMeta
import com.gprayer.app.core.RecitationController
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

/**
 * المشغّل لازم ياخد السورة كلها من الآية اللي واقف عليها، مش آية واحدة:
 * play(s, a, a) كان بيخلّي رقم الآية والتظليل واقفين للأبد.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33], qualifiers = "ar-rEG-w411dp-h891dp-xxhdpi")
class RecitationRangeTest {

    @Test
    fun playingFromAnAyahCoversTheRestOfTheSurah() {
        Prefs.init(RuntimeEnvironment.getApplication())
        val controller = RecitationController.create(RuntimeEnvironment.getApplication())
        val total = QuranMeta.ayahCounts[1] // البقرة
        controller.play(2, 29, total)
        val state = controller.state
        assertEquals(2, state.surah)
        assertEquals(29, state.fromAyah)
        assertEquals(total, state.toAyah)
        controller.stop()
    }
}
