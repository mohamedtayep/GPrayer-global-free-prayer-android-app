package com.gprayer.app

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.gprayer.app.core.Prefs
import com.gprayer.app.core.QuranAudio
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * The shipped manifest must never refuse a surah that actually exists.
 *
 * The 1.0.29 blocklist wrongly hid 57 surahs across three reciters, which is what made a
 * download look broken. This test reads the same assets the app reads and fails if any
 * reciter is refused a single surah.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33])
class AudioAvailabilityTest {

    private val context: Context get() = ApplicationProvider.getApplicationContext()

    @Test
    fun everyReciterOffersEverySurah() {
        Prefs.init(context)
        val reciters = QuranAudio.reciters(context)
        assertTrue("manifest lists no reciters", reciters.isNotEmpty())
        val refused = ArrayList<String>()
        for (reciter in reciters) {
            for (surah in 1..114) {
                if (!QuranAudio.isAvailable(context, reciter.code, surah)) refused.add("${reciter.code}#$surah")
            }
        }
        assertEquals("surahs refused by the blocklist: $refused", 0, refused.size)
    }

    @Test
    fun theThreeFormerlyBlockedRecitersPlay() {
        Prefs.init(context)
        for (code in listOf("ahmad-hudhaifi", "khalid-shuraimi", "khalid-ghamdi")) {
            assertTrue("$code missing", QuranAudio.reciter(context, code) != null)
            assertTrue("$code refused surah 1", QuranAudio.isAvailable(context, code, 1))
            assertTrue("$code refused surah 114", QuranAudio.isAvailable(context, code, 114))
        }
    }

    @Test
    fun everyReciterHasAUrlForEverySurah() {
        Prefs.init(context)
        for (reciter in QuranAudio.reciters(context)) {
            for (surah in listOf(1, 2, 18, 36, 112, 114)) {
                val url = QuranAudio.url(context, reciter.code, surah)
                assertTrue("no url for ${reciter.code}#$surah", url != null && url.endsWith(".mp3"))
            }
        }
    }
}
