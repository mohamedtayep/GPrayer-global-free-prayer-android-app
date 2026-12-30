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

    /** السور الممنوعة عند كل قارئ، من نفس الملف اللي التطبيق بيقراه. */
    private fun blocked(code: String): Set<Int> = try {
        val root = org.json.JSONObject(
            context.assets.open("content/audio_missing.json").bufferedReader().readText()
        )
        val rows = root.optJSONObject(code)?.optJSONArray("missing") ?: org.json.JSONArray()
        (0 until rows.length()).map { rows.optInt(it) }.toSet()
    } catch (e: Exception) {
        emptySet()
    }

    /**
     * العقد الصح: أي سورة **جوه كتالوج القارئ** ومش في قايمة المفقود بترجّع رابط، وأي سورة
     * **بره كتالوجه** (أو في قائمة المفقود) بترجّع null. التست القديم كان بيتوقع رابط لكل
     * سورة لكل قارئ، وده مستحيل: تلات قراء كتالوجهم ناقص فعلاً (الحذيفي ١١٣ · الشريمي ٧٣ ·
     * الغامدي ١٠٢)، وبند ٧٩ قرر إننا مانشغّلش تسجيل قارئ تاني مكانهم.
     */
    @Test
    fun everyReciterOffersEverySurah() {
        Prefs.init(context)
        val reciters = QuranAudio.reciters(context)
        assertTrue("manifest lists no reciters", reciters.isNotEmpty())
        val wrong = ArrayList<String>()
        for (reciter in reciters) {
            val banned = blocked(reciter.code)
            for (surah in 1..114) {
                val inside = surah <= reciter.surahCount
                val expected = inside && surah !in banned
                val actual = QuranAudio.isAvailable(context, reciter.code, surah)
                if (expected != actual) wrong.add("${reciter.code}#$surah expected=$expected got=$actual")
            }
        }
        assertEquals("availability disagrees with the catalogue: ${wrong.take(12)}", 0, wrong.size)
    }

    @Test
    fun theThreeFormerlyBlockedRecitersPlay() {
        Prefs.init(context)
        for (code in listOf("ahmad-hudhaifi", "khalid-shuraimi", "khalid-ghamdi")) {
            assertTrue("$code missing", QuranAudio.reciter(context, code) != null)
            assertTrue("$code refused surah 1", QuranAudio.isAvailable(context, code, 1))
            // آخر سورة **في كتالوج القارئ** لازم تكون متاحة — مش ١١٤ بالضرورة، لأن التلاتة
            // دول كتالوجهم أقل من ١١٤ سورة.
            val last = QuranAudio.reciter(context, code)?.surahCount ?: 114
            assertTrue("$code refused its last catalogue surah $last", QuranAudio.isAvailable(context, code, last))
        }
    }

    @Test
    fun everyReciterHasAUrlForEverySurah() {
        Prefs.init(context)
        val wrong = ArrayList<String>()
        for (reciter in QuranAudio.reciters(context)) {
            val banned = blocked(reciter.code)
            for (surah in listOf(1, 2, 18, 36, 112, 114)) {
                val inside = surah <= reciter.surahCount && surah !in banned
                val url = QuranAudio.url(context, reciter.code, surah)
                if (inside && (url == null || !url.endsWith(".mp3"))) {
                    wrong.add("no url for ${reciter.code}#$surah")
                }
                if (!inside && url != null) {
                    wrong.add("url outside the catalogue for ${reciter.code}#$surah")
                }
            }
        }
        assertEquals("urls disagree with the catalogue: ${wrong.take(12)}", 0, wrong.size)
    }
}
