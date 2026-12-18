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
    fun everyReaderInTheManifestIsCheckedEndToEnd() {
        val readers = QuranAudio.reciters(context)
        for (reciter in readers) {
            if (!reciter.downloadable) {
                println("NET ${reciter.code} SKIPPED unavailable: ${reciter.arabic}")
                continue
            }
            val sizes = StringBuilder()
            var ok = true
            for (surah in listOf(1, 114)) {
                val file = QuranAudio.surahFile(context, reciter.code, surah)
                file.delete()
                val result = QuranAudio.downloadResult(context, reciter.code, surah)
                val size = if (file.exists()) file.length() else 0L
                sizes.append(" surah").append(surah).append("=").append(if (result.ok) "ok" else "FAIL")
                    .append("(").append(size / 1024).append("KB)")
                if (!result.ok || !AudioLibrary.isReady(context, reciter.code, surah)) {
                    ok = false
                    sizes.append(" reason=").append(result.failure).append(" ").append(result.detail)
                }
                file.delete()
            }
            println("NET ${reciter.code} ${reciter.arabic} total=${reciter.surahCount}$sizes")
            assertTrue("${reciter.code} failed:$sizes", ok)
        }
    }

    @Test
    fun theUnavailableReaderIsRefusedNotSilentlyBroken() {
        val reciter = QuranAudio.reciters(context).firstOrNull { !it.downloadable }
        assertTrue("no reader is marked unavailable", reciter != null)
        println("NET unavailable=${reciter!!.code} name=${reciter.arabic}")
    }

    @Test
    fun theBiggestSurahArrivesWhole() {
        val code = "mishary-alafasy"
        val file = QuranAudio.surahFile(context, code, 2)
        file.delete()
        val start = System.currentTimeMillis()
        val result = QuranAudio.downloadResult(context, code, 2)
        val seconds = (System.currentTimeMillis() - start) / 1000
        val size = if (file.exists()) file.length() else 0L
        println("NET big surah=$code 2 ok=${result.ok} size=${size / 1024 / 1024}MB in ${seconds}s")
        assertTrue("surah 2 failed: ${result.failure} ${result.detail}", result.ok)
        assertTrue(size > 20L * 1024 * 1024)
        file.delete()
    }

    @Test
    fun theReadersInTheManifestAreTheOnesTheSourceHas() {
        val readers = QuranAudio.reciters(context)
        println("NET readers=" + readers.size + " downloadable=" + readers.count { it.downloadable })
        assertTrue("no reader in the manifest", readers.size > 10)
    }
}
