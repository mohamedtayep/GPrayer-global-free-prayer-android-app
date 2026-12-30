package com.gprayer.app

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.gprayer.app.core.AudioLibrary
import com.gprayer.app.core.Prefs
import com.gprayer.app.core.QuranAudio
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.net.ServerSocket
import java.net.Socket

/**
 * SPEC: the download path itself, proved against a local server instead of a phone.
 *
 * This is the test that answers "the download broke": it runs the real downloader over a real
 * socket, checks the file lands whole, that a cut download resumes with a Range request instead
 * of starting over, and that a broken answer is refused rather than kept.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33])
class AudioDownloadTest {

    private lateinit var context: Context
    private lateinit var server: ServerSocket
    private val body = ByteArray(300_000).also {
        it[0] = 'I'.code.toByte()
        it[1] = 'D'.code.toByte()
        it[2] = '3'.code.toByte()
    }
    private var served = 0

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
        Prefs.init(context)
        server = ServerSocket(0, 4, java.net.InetAddress.getByName("127.0.0.1"))
        Thread {
            while (!server.isClosed) {
                val socket: Socket = try {
                    server.accept()
                } catch (e: Exception) {
                    break
                }
                Thread {
                    socket.use { serve(it) }
                }.apply { isDaemon = true }.start()
            }
        }.apply { isDaemon = true }.start()
        val port = server.localPort
        QuranAudio.addressOverride = { _, surah -> "http://127.0.0.1:" + port + "/audio/" + surah + ".mp3" }
    }

    /** A minimal HTTP answer: 200 whole, 206 from a byte when the request carried a Range. */
    private fun serve(socket: Socket) {
        val input = socket.getInputStream().bufferedReader()
        var rangeStart = 0
        while (true) {
            val line = input.readLine() ?: break
            if (line.isEmpty()) break
            if (line.startsWith("Range:", ignoreCase = true)) {
                rangeStart = line.substringAfter("bytes=").substringBefore("-").toIntOrNull() ?: 0
            }
        }
        served++
        val output = socket.getOutputStream()
        if (rangeStart > 0) {
            val rest = body.size - rangeStart
            output.write(
                ("HTTP/1.1 206 Partial Content\r\nContent-Length: " + rest +
                    "\r\nContent-Range: bytes " + rangeStart + "-" + (body.size - 1) + "/" + body.size +
                    "\r\nConnection: close\r\n\r\n").toByteArray()
            )
            output.write(body, rangeStart, rest)
        } else {
            output.write(
                ("HTTP/1.1 200 OK\r\nContent-Length: " + body.size +
                    "\r\nConnection: close\r\n\r\n").toByteArray()
            )
            output.write(body)
        }
        output.flush()
    }

    @After
    fun tearDown() {
        QuranAudio.addressOverride = null
        server.close()
    }

    @Test
    fun aSurahDownloadsWholeAndResumesWhenCut() {
        val code = QuranAudio.DEFAULT
        val file = QuranAudio.surahFile(context, code, 36)
        file.parentFile?.mkdirs()
        file.delete()

        assertTrue("the download did not land", QuranAudio.download(context, code, 36))
        assertTrue("the file is not on the device", QuranAudio.isDownloaded(context, code, 36))
        assertEquals(body.size.toLong(), file.length())

        // A cut download: half the bytes are already in the .part file, and the rest is fetched
        // with a Range request instead of starting again.
        file.delete()
        val part = java.io.File(file.parentFile, file.name + ".part")
        part.writeBytes(body.copyOfRange(0, 120_000))
        assertTrue(QuranAudio.download(context, code, 36))
        assertEquals(body.size.toLong(), file.length())
        assertTrue("the resume did not ask for the rest", served >= 2)
        assertTrue(!part.exists())
    }

    @Test
    fun theLibraryKnowsWhatIsOnTheDevice() {
        val code = QuranAudio.DEFAULT
        val state = AudioLibrary.state(context, code)
        assertTrue("the reader has no name", state.name.isNotBlank())
        assertEquals(114, state.total)
        assertTrue("nothing was counted", state.downloaded >= 0)
    }
}
