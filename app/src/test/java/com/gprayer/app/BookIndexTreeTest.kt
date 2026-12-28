package com.gprayer.app

import com.gprayer.app.core.BookIndex
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * SPEC: the book's index is a tree with real positions. A closed row hides its chapters, an open
 * one shows them, the reader's own row is known, and an offset lands on the page that holds it.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33])
class BookIndexTreeTest {

    private fun book(json: String) = JSONObject(json)

    private val sample = """
        {"index":[
          {"id":"a","title":"كتاب الإيمان","level":1,"start":0},
          {"id":"a1","title":"باب الإخلاص","level":2,"start":120},
          {"id":"a1x","title":"فصل في النية","level":3,"start":200},
          {"id":"a2","title":"باب التوبة","level":2,"start":400},
          {"id":"b","title":"كتاب الصلاة","level":1,"start":900}
        ]}
    """.trimIndent()

    private val pageOffsets = listOf(0, 100, 300, 500, 800, 1000)

    @Test
    fun rowsNestByLevel() {
        val roots = BookIndex.parse(book(sample), pageOffsets)
        assertEquals("two books at the top", 2, roots.size)
        assertEquals("the first book holds two chapters", 2, roots[0].children.size)
        assertEquals("the first chapter holds one section", 1, roots[0].children[0].children.size)
        assertEquals("the second book is a chapter-less part", 0, roots[1].children.size)
    }

    @Test
    fun anOffsetLandsOnThePageThatHoldsIt() {
        assertEquals(1, BookIndex.pageOf(0, pageOffsets))
        assertEquals(1, BookIndex.pageOf(99, pageOffsets))
        assertEquals(2, BookIndex.pageOf(100, pageOffsets))
        assertEquals(4, BookIndex.pageOf(650, pageOffsets))
        assertEquals(6, BookIndex.pageOf(5000, pageOffsets))
        val roots = BookIndex.parse(book(sample), pageOffsets)
        assertEquals("the chapter that starts at 120 is on page 2", 2, roots[0].children[0].page)
    }

    @Test
    fun closingARowHidesWhatIsUnderIt() {
        val roots = BookIndex.parse(book(sample), pageOffsets)
        val all = BookIndex.rows(roots, emptySet())
        assertEquals("every row when all are open", 5, all.size)
        assertEquals("the first row is a book, the second its chapter", listOf(0, 1, 2, 1, 0), all.map { it.depth })

        val closed = BookIndex.rows(roots, setOf("a"))
        assertEquals("closing the first book leaves the other book and itself", 2, closed.size)
        assertEquals("كتاب الإيمان", closed[0].node.title)
        assertTrue("a closed row is not open", !closed[0].open)

        val closedChapter = BookIndex.rows(roots, setOf("a1"))
        assertEquals("closing a chapter hides only its section", 4, closedChapter.size)
    }

    @Test
    fun theReaderRowIsTheLastOneThatStartsBeforeThePage() {
        val roots = BookIndex.parse(book(sample), pageOffsets)
        assertEquals("باب الإخلاص", BookIndex.currentAt(roots, 2)?.title)
        assertEquals("باب التوبة", BookIndex.currentAt(roots, 3)?.title)
        assertEquals("باب التوبة", BookIndex.currentAt(roots, 4)?.title)
        assertEquals("كتاب الصلاة", BookIndex.currentAt(roots, 5)?.title)
    }
}
