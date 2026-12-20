package com.gprayer.app

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.gprayer.app.core.QcfFonts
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

/** SPEC: the user's decision (20 Dec) - ten packs, one page font each, 604 pages. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33], qualifiers = "ar-rEG-w411dp-h891dp-xxhdpi")
class QcfFontsTest {

    private val context: Context get() = ApplicationProvider.getApplicationContext()

    private fun packZip(entries: Int): File {
        val pack = QcfFonts.packs(context).first()
        val zip = QcfFonts.zip(context, pack)
        zip.parentFile?.mkdirs()
        ZipOutputStream(zip.outputStream()).use { out ->
            for (page in 1..entries) {
                out.putNextEntry(ZipEntry("p%03d.ttf".format(page)))
                out.write("font-$page".toByteArray())
                out.closeEntry()
            }
        }
        return zip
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
    fun aPageKnowsItsPackAndItsFile() {
        assertEquals("qcf-07", QcfFonts.packOf(context, 378)?.id)
        assertEquals("p378.ttf", QcfFonts.page(context, 378)?.file)
        assertEquals("qcf-08", QcfFonts.packOf(context, 441)?.id)
        assertEquals("p441.ttf", QcfFonts.page(context, 441)?.file)
        assertEquals("qcf-10", QcfFonts.packOf(context, 604)?.id)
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
        val pack = QcfFonts.packs(context).first()
        val zip = packZip(2)
        val known = pack.copy(bytes = zip.length())
        assertTrue(QcfFonts.isDownloaded(context, known))
        val file = QcfFonts.extract(context, known, 1)
        assertNotNull("the page was not unpacked", file)
        assertEquals("font-1", file!!.readText())
        assertEquals(file.absolutePath, QcfFonts.extract(context, known, 1)?.absolutePath)
        zip.delete()
        File(context.cacheDir, "qcf").deleteRecursively()
    }

    @Test
    fun thePagesAroundTheOneOnScreenAreUnpacked() {
        val pack = QcfFonts.packs(context).first()
        val zip = packZip(10)
        val known = pack.copy(bytes = zip.length())
        QcfFonts.prefetchAround(context, known, 5, radius = 2)
        val cached = File(context.cacheDir, "qcf").listFiles()
            ?.filter { it.name.endsWith(".ttf") } ?: emptyList()
        assertEquals(5, cached.size)
        assertTrue(cached.any { it.name == "p003.ttf" })
        assertTrue(cached.any { it.name == "p007.ttf" })
        zip.delete()
        File(context.cacheDir, "qcf").deleteRecursively()
    }
}
