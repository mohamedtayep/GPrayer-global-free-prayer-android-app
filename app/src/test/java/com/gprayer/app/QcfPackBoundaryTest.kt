package com.gprayer.app

import android.content.Context
import android.graphics.Typeface
import androidx.test.core.app.ApplicationProvider
import com.gprayer.app.core.QcfFonts
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File

/**
 * The page across a pack boundary: page 60 ends qcf-01 and page 61 begins qcf-02. Both are put
 * where the app keeps its packs, so the store's own path runs - isDownloaded with the manifest's
 * size and sha256, the unpack, and the file handed to the font layer. This is the path a phone
 * runs, not a shortcut.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33])
class QcfPackBoundaryTest {

    private val context: Context get() = ApplicationProvider.getApplicationContext()

    @After
    fun restore() {
        QcfFonts.loader = { file -> QcfFonts.realLoader(file) }
        QcfFonts.forget()
    }

    @Test
    fun bothSidesOfAPackBoundaryHandTheirOwnPageFontToTheFontLayer() {
        val dir = File(context.filesDir, "qcf").apply { mkdirs() }
        for (id in listOf("qcf-01", "qcf-02")) {
            val source = File("/tmp/$id.zip")
            if (!source.isFile) {
                println("skipped: $id.zip is not on this machine")
                return
            }
            source.copyTo(File(dir, "$id.zip"), overwrite = true)
        }
        val handed = HashMap<Int, Long>()
        QcfFonts.loader = { file ->
            handed[file.name.removePrefix("p").removeSuffix(".ttf").toIntOrNull() ?: -1] = file.length()
            Typeface.DEFAULT
        }
        for (page in listOf(60, 61)) {
            val pack = QcfFonts.packOf(context, page)
            assertTrue("page $page has no pack in the manifest", pack != null)
            assertTrue("page $page's pack is not reported downloaded", QcfFonts.isDownloaded(context, pack!!))
            assertTrue("page $page did not end as a font", QcfFonts.font(context, page) != null)
        }
        assertTrue("page 60 never reached the font layer", handed.containsKey(60))
        assertTrue("page 61 never reached the font layer", handed.containsKey(61))
        assertEquals("page 61 was handed the wrong file size", true, (handed[61] ?: 0L) > 100000L)
    }
}
