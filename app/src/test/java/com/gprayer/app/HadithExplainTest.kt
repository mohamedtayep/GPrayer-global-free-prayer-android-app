package com.gprayer.app

import com.gprayer.app.core.HadithExplain
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * SPEC: no commentary book is shipped, so the button opens the encyclopedia online. The link
 * must carry the hadith's own opening words, encoded, and never a local file.
 */
class HadithExplainTest {

    @Test
    fun theLinkCarriesTheHadithTextEncoded() {
        val url = HadithExplain.url("إنما الأعمال بالنيات، وإنما لكل امرئ ما نوى")
        assertTrue("not https", url.startsWith("https://dorar.net/"))
        assertTrue("the Arabic is not encoded", !url.contains("إنما"))
        assertTrue("no query", url.contains("q=%D8"))
    }

    @Test
    fun aLongHadithIsTrimmedAndWhitespaceCollapsed() {
        val long = "  " + "كلمة ".repeat(60)
        val url = HadithExplain.url(long)
        val query = java.net.URLDecoder.decode(url.substringAfter("q="), "UTF-8")
        assertEquals(60, query.length)
        assertTrue("double spaces survived", !query.contains("  "))
    }
}
