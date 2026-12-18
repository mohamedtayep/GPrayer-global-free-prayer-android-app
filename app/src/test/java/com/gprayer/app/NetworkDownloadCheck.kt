package com.gprayer.app

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.gprayer.app.core.AudioLibrary
import com.gprayer.app.core.Prefs
import com.gprayer.app.core.QuranAudio
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * The app's own downloader against the real source, run by hand on a machine with a network.
 * It is ignored in the normal suite so the build never depends on the internet; to run it:
 *
 *   ./gradlew :app:testDebugUnitTest --tests '*NetworkDownloadCheck'
 *
 * It answers the question a phone answers: does this reader's file actually arrive, whole and
 * playable, from the address the app would use.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33])
class NetworkDownloadCheck {

    private lateinit var context: Context

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
        Prefs.init(context)
    }

    @Test
    fun threeReadersDownloadTheirFirstAndLastSurah() {
        val readers = listOf("mishary-alafasy", "abdulrahman-sudais", "maher-muaiqly")
        for (code in readers) {
            for (surah in listOf(1, 114)) {
                QuranAudio.surahFile(context, code, surah).delete()
                val result = QuranAudio.downloadResult(context, code, surah)
                println("NET $code $surah -> ok=${result.ok} failure=${result.failure} ${result.detail}")
                assertTrue("$code surah $surah failed: ${result.failure} ${result.detail}", result.ok)
                assertTrue(AudioLibrary.isReady(context, code, surah))
            }
        }
    }

    @Test
    fun theReadersInTheManifestAreTheOnesTheSourceHas() {
        val readers = QuranAudio.reciters(context)
        println("NET readers=" + readers.size + " downloadable=" + readers.count { it.downloadable })
        assertTrue("no reader in the manifest", readers.size > 10)
    }
}
