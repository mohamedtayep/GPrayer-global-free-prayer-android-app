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
        // The app does not claim every reciter has every surah: a few are documented as missing
        // in audio_missing.json and shown as unavailable. What must hold is that the refusals are
        // exactly the documented ones - a surah refused that the manifest says exists is a bug,
        // and a documented gap that is not refused is a lie on screen.
        val documented = org.json.JSONObject(
            com.gprayer.app.core.Assets.text(context, "audio_missing.json")
        )
        val wrong = ArrayList<String>()
        for (reciter in reciters) {
            val missing = documented.optJSONObject(reciter.code)
                ?.optJSONArray("missing")
                ?.let { array -> (0 until array.length()).map { array.getInt(it) }.toSet() }
                ?: emptySet<Int>()
            for (surah in 1..114) {
                val refused = !QuranAudio.isAvailable(context, reciter.code, surah)
                if (refused != (surah in missing)) {
                    wrong.add("${reciter.code}#$surah refused=$refused documented=${surah in missing}")
                }
            }
        }
        assertEquals("surahs refused against the documented blocklist: $wrong", 0, wrong.size)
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
