package com.gprayer.app

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.gprayer.app.core.BookIndex
import com.gprayer.app.core.BookStore
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * السيرة أكبر كتاب في التطبيق (٤٫٢ ميجا JSON و٢١٦٣ صف فهرس). الاختبار بيتأكد إنها بتتحمّل
 * كاملة، وإن الفهرس بيتقري مرة واحدة وبيتقري من الكاش بعد كده.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33], qualifiers = "ar-rEG-w411dp-h891dp-xxhdpi")
class BookStoreTest {

    private fun ctx(): Context = ApplicationProvider.getApplicationContext()

    @Test
    fun seerahLoadsWholeAndStaysCached() {
        val context = ctx()
        var loaded: BookStore.Book? = null
        BookStore.load(context, "seerah") { loaded = it }
        val book = loaded ?: error("السيرة ما اتحمّلتش")
        assertTrue("فيه صفحات", book.pages.isNotEmpty())
        assertTrue("فيه فهرس", book.roots.isNotEmpty())
        val rows = BookIndex.rows(book.roots, emptySet())
        println("SEERAH pages=" + book.pages.size + " index rows=" + rows.size)
        assertTrue("الفهرس كبير زي ما هو", rows.size > 1000)
        assertNotNull("الكتاب اتخزن في الكاش", BookStore.cached("seerah"))
    }
}
