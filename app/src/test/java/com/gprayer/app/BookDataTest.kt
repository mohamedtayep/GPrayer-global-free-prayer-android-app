package com.gprayer.app

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.gprayer.app.core.BookIndex
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.util.zip.GZIPInputStream

/**
 * SPEC: a book's index is data, and data can be wrong. Every shipped book must carry a real
 * index: rows in reading order, positions inside the book, unique ids, sane levels.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33])
class BookDataTest {

    private fun book(context: Context, name: String): JSONObject {
        // the build unpacks the .gz while it packages, so the asset is already plain JSON
        val bytes = context.assets.open("content/$name.json").use { it.readBytes() }
        val text = if (bytes.size > 2 && bytes[0] == 0x1f.toByte() && bytes[1] == 0x8b.toByte()) {
            String(GZIPInputStream(bytes.inputStream()).readBytes(), Charsets.UTF_8)
        } else {
            String(bytes, Charsets.UTF_8)
        }
        return JSONObject(text)
    }

    @Test
    fun everyBookCarriesARealIndex() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val report = StringBuilder("book\tpages\trows\tlevels\tfirst\tlast\n")
        for (name in listOf("book_tibb_nabawi", "book_riyad_salihin", "book_nawawi40")) {
            val json = book(context, name)
            val pages = json.optJSONArray("pages")?.length() ?: 0
            assertTrue("$name has no pages", pages > 0)
            val offsets = ArrayList<Int>(pages)
            var at = 0
            for (i in 0 until pages) {
                offsets.add(at)
                at += json.optJSONArray("pages")!!.optString(i).length
            }
            val roots = BookIndex.parse(json, offsets)
            val rows = BookIndex.flatten(roots)
            assertTrue("$name has no index", rows.isNotEmpty())
            assertEquals("$name ids are unique", rows.size, rows.map { it.id }.toSet().size)
            for (row in rows) {
                assertTrue("$name row '${row.title}' page ${row.page} is inside the book", row.page in 1..pages)
                assertTrue("$name row '${row.title}' level ${row.level}", row.level in 1..5)
            }
            val ordered = rows.map { it.page }
            assertEquals("$name rows are in reading order", ordered.sorted(), ordered)
            report.append(name).append('\t').append(pages).append('\t').append(rows.size)
                .append('\t').append(rows.map { it.level }.distinct().sorted()).append('\t')
                .append(rows.first().title.take(30)).append('\t').append(rows.last().title.take(30)).append('\n')
        }
        println(report)
    }
}
