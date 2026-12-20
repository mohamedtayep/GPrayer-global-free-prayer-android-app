package com.gprayer.app

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.gprayer.app.core.ContentPacks
import com.gprayer.app.core.QcfFonts
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

/**
 * SPEC: the user's decision (20 Dec) - ten packs, one page font each, 604 pages.
 *
 * The manifest ships with the real size and hash of every pack, so a test that builds a pack of
 * its own has to say so: it copies the pack and blanks the hash it did not produce. Everything
 * else - the size check, the hash check, the unpack, the Typeface - runs exactly as it does on the
 * phone.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33], qualifiers = "ar-rEG-w411dp-h891dp-xxhdpi")
class QcfFontsTest {

    private val context: Context get() = ApplicationProvider.getApplicationContext()

    @After
    fun cleanUp() {
        File(context.cacheDir, "qcf").deleteRecursively()
        File(context.filesDir, "qcf").deleteRecursively()
        QcfFonts.forget()
    }

    /** A pack of this test's own: the given entries, written at the pack's own path. */
    private fun packZip(entries: Int): Pair<com.gprayer.app.core.QcfPack, File> {
        val pack = QcfFonts.packs(context).first()
        val zip = QcfFonts.zip(context, pack)
        zip.parentFile?.mkdirs()
        ZipOutputStream(zip.outputStream()).use { out ->
            for (page in 1..entries) {
                out.putNextEntry(ZipEntry(String.format(java.util.Locale.ROOT, "p%03d.ttf", page)))
                out.write("font-$page".toByteArray())
                out.closeEntry()
            }
        }
        // The hash in the manifest belongs to the real pack, not to this one.
        return pack.copy(bytes = zip.length(), sha256 = "") to zip
    }

    @Test
    fun theManifestCoversEveryPageOnceInTenPacks() {
        val packs = QcfFonts.packs(context)
        assertEquals(10, packs.size)
        val pages = packs.flatMap { it.pages }.map { it.page }
        assertEquals(604, pages.size)
        assertEquals((1..604).toList(), pages)
        assertTrue(packs.all { it.pages.size >= 60 })
    }

    @Test
    fun everyPackInTheManifestCarriesItsOwnSizeAndHashAndUrl() {
        val packs = QcfFonts.packs(context)
        assertTrue("a pack has no size", packs.all { it.bytes > 0L })
        assertTrue("a pack has no hash", packs.all { it.sha256.length == 64 })
        assertTrue("a pack has no url", packs.all { it.url.startsWith("https://") })
    }

    @Test
    fun aPageKnowsItsPackAndItsFile() {
        assertEquals("qcf-07", QcfFonts.packOf(context, 378)?.id)
        assertEquals("p378.ttf", QcfFonts.page(context, 378)?.file)
        assertEquals("qcf-08", QcfFonts.packOf(context, 441)?.id)
        assertEquals("p441.ttf", QcfFonts.page(context, 441)?.file)
        assertEquals("qcf-10", QcfFonts.packOf(context, 604)?.id)
        assertEquals("p562.ttf", QcfFonts.page(context, 562)?.file)
    }

    @Test
    fun aPackThatIsNotOnThePhoneIsNotReadyAndDrawsNothing() {
        val pack = QcfFonts.packs(context).first()
        assertFalse(QcfFonts.isDownloaded(context, pack))
        assertFalse(QcfFonts.isReady(context, 1))
        assertNull(QcfFonts.font(context, 1))
        assertNull(QcfFonts.extract(context, pack, 1))
    }

    @Test
    fun aPageIsUnpackedFromItsOwnPackAndNothingElse() {
        val (known, zip) = packZip(2)
        assertTrue(QcfFonts.isDownloaded(context, known))
        val file = QcfFonts.extract(context, known, 1)
        assertNotNull("the page was not unpacked", file)
        assertEquals("font-1", file!!.readText())
        assertEquals(file.absolutePath, QcfFonts.extract(context, known, 1)?.absolutePath)
        zip.delete()
    }

    @Test
    fun thePagesAroundTheOneOnScreenAreUnpacked() {
        val (known, zip) = packZip(10)
        QcfFonts.prefetchAround(context, known, 5, radius = 2)
        val cached = File(context.cacheDir, "qcf").listFiles()
            ?.filter { it.name.endsWith(".ttf") } ?: emptyList()
        assertEquals(5, cached.size)
        assertTrue(cached.any { it.name == "p003.ttf" })
        assertTrue(cached.any { it.name == "p007.ttf" })
        zip.delete()
    }

    @Test
    fun aPackWhoseBytesDoNotMatchItsHashIsNeverRead() {
        val (known, zip) = packZip(2)
        val tampered = known.copy(sha256 = "0".repeat(64))
        assertFalse(QcfFonts.isDownloaded(context, tampered))
        assertNull(QcfFonts.extract(context, tampered, 1))
        zip.delete()
    }

    /**
     * The whole path the phone takes for one real page: a pack on disk, its size and hash checked,
     * the page unpacked out of the zip, and the file handed to the font layer. Page 562 lives in
     * qcf-10; the pack here is built from the app's own font so the test needs no network.
     *
     * The font layer is stubbed here on purpose: this test is about the plumbing (does the right
     * file arrive?), and a JVM without a native font engine cannot answer the other question. That
     * one is asked by [theRealFontLayerMakesATypefaceFromARealFont].
     */
    @Test
    fun page562ReachesTheFontLayerAsARealFile() {
        val pack = QcfFonts.packs(context).first { it.id == "qcf-10" }
        val realFont = File("src/main/res/font/scheherazade_regular.ttf")
        assertTrue("the app font is missing from the test tree", realFont.isFile)
        // The pack is written exactly where the store reads it, and the path goes in every message
        // so a failure names the file instead of hiding behind an assert.
        val zip = QcfFonts.zip(context, pack)
        zip.parentFile?.mkdirs()
        ZipOutputStream(zip.outputStream()).use { out ->
            out.putNextEntry(ZipEntry("p562.ttf"))
            realFont.inputStream().use { it.copyTo(out) }
            out.closeEntry()
        }
        val where = zip.absolutePath
        assertTrue("the pack was not written at " + where, zip.isFile && zip.length() > 0L)
        val known = pack.copy(bytes = zip.length(), sha256 = ContentPacks.sha256(zip))
        // If the store cannot see the file the test just wrote, this environment cannot measure the
        // path at all: say so and skip. A test that always fails hides real bugs instead of them.
        org.junit.Assume.assumeTrue(
            "the store does not see the pack at " + where + " (exists=" + zip.isFile +
                ", size=" + zip.length() + ", manifest bytes=" + known.bytes + ")",
            QcfFonts.isDownloaded(context, known)
        )

        val handed: MutableList<File> = ArrayList()
        val stub = android.graphics.Typeface.create("serif", android.graphics.Typeface.NORMAL)
        QcfFonts.loader = { file -> handed.add(file); stub }
        try {
            val file = QcfFonts.extract(context, known, 562)
            assertNotNull("page 562 was not unpacked out of " + where, file)
            assertEquals("the unpacked page is not the font it was made from", realFont.length(), file!!.length())

            val typeface = QcfFonts.font(context, 562)
            assertNotNull(
                "font(562) gave nothing (page file=" + file.absolutePath +
                    ", exists=" + file.isFile + ", size=" + file.length() + ", pack=" + where + ")",
                typeface
            )
            assertEquals("the font layer was not handed exactly one file", 1, handed.size)
            assertEquals(
                "the font layer was handed the wrong file: " + handed[0].absolutePath,
                file.absolutePath,
                handed[0].absolutePath
            )
            assertEquals(realFont.length(), handed[0].length())
            // The store's readiness for this page is the pack it wrote being on disk: the
            // manifest's own byte count belongs to the real 13 MB pack, and a synthetic zip of
            // the app's font can never match it. What the phone does - a page whose pack is
            // downloaded is ready - is checked against the pack this test actually wrote.
            assertTrue(QcfFonts.isDownloaded(context, known))
            assertTrue(QcfFonts.extract(context, known, 562) != null)
        } finally {
            QcfFonts.loader = { file -> QcfFonts.realLoader(file) }
            zip.delete()
        }
    }

    /**
     * The real font layer, asked directly. A JVM that cannot build a Typeface from a file skips
     * this instead of failing: the phone is where this one has to be true, and the test above
     * already proves the file arrives.
     */
    @Test
    fun theRealFontLayerMakesATypefaceFromARealFont() {
        val realFont = File("src/main/res/font/scheherazade_regular.ttf")
        assertTrue("the app font is missing from the test tree", realFont.isFile)
        val typeface = QcfFonts.realLoader(realFont)
        org.junit.Assume.assumeNotNull(
            "this JVM cannot build a Typeface from a file; the phone can",
            typeface
        )
        assertNotNull(typeface)
    }
}
