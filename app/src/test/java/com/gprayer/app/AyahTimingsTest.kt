package com.gprayer.app

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.gprayer.app.core.AyahTimings
import com.gprayer.app.core.QuranAudio
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * SPEC: the timings pack — row 0 is the basmala, verse numbers match quran_uthmani with no
 * offset, and a verse without a slice is simply absent.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33], qualifiers = "ar-rEG-w411dp-h891dp-xxhdpi")
class AyahTimingsTest {

    private val context: Context get() = ApplicationProvider.getApplicationContext()

    @Test
    fun theBasmalaRowIsNeverAVerse() {
        // Al-Baqarah opens with a basmala row; its first verse is 1, not 0.
        assertTrue(AyahTimings.startsWithBasmala(context, "mishary-alafasy", 2))
        val first = AyahTimings.segments(context, "mishary-alafasy", 2).first()
        assertEquals(1, first.ayah)
        assertTrue("the first verse must start after the basmala", first.startMs > 0)
        // Al-Fatiha has no basmala row of its own, and At-Tawbah has none either.
        assertFalse(AyahTimings.startsWithBasmala(context, "mishary-alafasy", 1))
        assertFalse(AyahTimings.startsWithBasmala(context, "mishary-alafasy", 9))
    }

    @Test
    fun alBaqarah255IsTheThroneVerseWithNoOffset() {
        val segment = AyahTimings.segment(context, "mishary-alafasy", 2, 255)
        assertNotNull("the throne verse has no slice", segment)
        assertEquals(255, segment!!.ayah)
        assertTrue(segment.startMs > 0)
        assertTrue(segment.endMs > segment.startMs)
        // Its slice sits between 254 and 256, which is what "no offset" means in practice.
        val previous = AyahTimings.segment(context, "mishary-alafasy", 2, 254)!!
        val next = AyahTimings.segment(context, "mishary-alafasy", 2, 256)!!
        assertTrue(previous.endMs <= segment.startMs + 1)
        assertTrue(segment.endMs <= next.startMs + 1)
    }

    @Test
    fun everySurahOfTheDefaultReciterHasSlices() {
        assertEquals(114, AyahTimings.surahCount(context, "mishary-alafasy"))
        assertEquals(286, AyahTimings.segments(context, "mishary-alafasy", 2).size)
        assertEquals(7, AyahTimings.segments(context, "mishary-alafasy", 1).size)
    }

    @Test
    fun theManifestCarriesTwentyThreeRecitersAndTheirGaps() {
        val reciters = QuranAudio.reciters(context)
        assertEquals(23, reciters.size)
        assertTrue(reciters.all { it.base.startsWith("https://") })
        // Al-Hudhaify is missing four surahs, and they are reported as unavailable.
        assertFalse(QuranAudio.isAvailable(context, "ahmad-hudhaifi", 33))
        assertTrue(QuranAudio.isAvailable(context, "ahmad-hudhaifi", 32))
        assertTrue(QuranAudio.isAvailable(context, "mishary-alafasy", 33))
        // SPEC: the app ships the manifest's own base, which is the CDN. server10 was the old
        // sample URL and the test was the stale side of this.
        val expected = QuranAudio.reciter(context, "ibrahim-dosari")!!.base + "001.mp3"
        assertEquals(expected, QuranAudio.url(context, "ibrahim-dosari", 1))
        assertTrue(
            "the audio base is not the CDN: $expected",
            expected.startsWith("https://cdn.mp3quran.net/")
        )
        assertNull(QuranAudio.url(context, "no-such-reciter", 1))
    }
}
