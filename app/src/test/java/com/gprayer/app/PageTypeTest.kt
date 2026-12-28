package com.gprayer.app

import com.gprayer.app.ui.views.PageType
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** SPEC: the sheet's width sets the type, the reader's choice scales it, the fit is the ceiling. */
class PageTypeTest {

    @Test
    fun theSheetWidthSetsTheSize() {
        val narrow = PageType.base(320f)
        val phone = PageType.base(411f)
        val tablet = PageType.base(700f)
        assertTrue("a wider sheet sets a bigger page: $narrow < $phone < $tablet", narrow < phone && phone < tablet)
        assertTrue("a phone's page is readable: $phone", phone in 20f..32f)
    }

    @Test
    fun theFitIsACeilingAndNeverATarget() {
        // the print fills this sheet at 30sp: no choice can grow past it
        assertEquals(30f, PageType.target(26f, 30f, 1.18f), 0.01f)
        assertEquals(26f, PageType.target(26f, 30f, 1f), 0.01f)
        // smaller is always smaller, even when the fit would allow more
        assertEquals(22.1f, PageType.target(26f, 30f, 0.85f), 0.01f)
        // a page the print leaves room on grows with the choice
        assertEquals(30.68f, PageType.target(26f, 60f, 1.18f), 0.01f)
    }
}
