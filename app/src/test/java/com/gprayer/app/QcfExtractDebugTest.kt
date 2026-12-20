package com.gprayer.app

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.gprayer.app.core.ContentPacks
import com.gprayer.app.core.QcfFonts
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

/** Prints why the store does or does not unpack a page, so the answer is read not guessed. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33], qualifiers = "ar-rEG-w411dp-h891dp-xxhdpi")
class QcfExtractDebugTest {

    @Test
    fun why() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        File(context.filesDir, "qcf").deleteRecursively()
        File(context.cacheDir, "qcf").deleteRecursively()
        QcfFonts.forget()
        val base = QcfFonts.packs(context).first()
        val zip = QcfFonts.zip(context, base)
        zip.parentFile?.mkdirs()
        ZipOutputStream(zip.outputStream()).use { out ->
            for (page in 1..2) {
                out.putNextEntry(ZipEntry(String.format(java.util.Locale.ROOT, "p%03d.ttf", page)))
                out.write("font-$page".toByteArray())
                out.closeEntry()
            }
        }
        val known = base.copy(bytes = zip.length(), sha256 = "")
        println("DBG zip=" + zip.absolutePath + " exists=" + zip.isFile + " len=" + zip.length())
        println("DBG downloaded=" + QcfFonts.isDownloaded(context, known))
        val entry = base.pages.firstOrNull { it.page == 1 }
        println("DBG entry=" + entry)
        println("DBG pageFile parent=" + (runCatching { QcfFonts.extract(context, known, 1) }.getOrNull()?.absolutePath))
        val target = File(context.cacheDir, "qcf/p001.ttf")
        println("DBG cacheFile=" + target.absolutePath + " exists=" + target.isFile + " len=" + target.length())
        val zipEntries = runCatching {
            java.util.zip.ZipFile(zip).use { z -> z.entries().toList().map { it.name } }
        }.getOrElse { listOf("ERR " + it) }
        println("DBG zipEntries=" + zipEntries)
        println("DBG sha=" + ContentPacks.sha256(zip))
    }
}
