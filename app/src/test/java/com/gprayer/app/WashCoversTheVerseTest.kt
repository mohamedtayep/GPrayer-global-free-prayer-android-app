package com.gprayer.app

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * SPEC (محمد، ٢٩ ديسمبر): الظل لازم يغطي نص الآية بالحرف، شريحة لكل سطر فيها الآية.
 * الحالتان اللي محمد شافهم: صفحة ١٤ آية ١٨، وصفحة ٤ آية ١٩ (وضع النص).
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33])
class WashCoversTheVerseTest {

    private fun pageView(page: Int): com.gprayer.app.ui.views.WrittenPageView {
        val context = androidx.test.core.app.ApplicationProvider.getApplicationContext<android.app.Application>()
        val view = com.gprayer.app.ui.views.WrittenPageView(context)
        view.setPage(context, page, com.gprayer.app.core.Palette.of(context))
        view.measure(
            android.view.View.MeasureSpec.makeMeasureSpec(1080, android.view.View.MeasureSpec.EXACTLY),
            android.view.View.MeasureSpec.makeMeasureSpec(2160, android.view.View.MeasureSpec.EXACTLY)
        )
        view.layout(0, 0, 1080, 2160)
        return view
    }

    @Test
    fun washOnPage14Verse18CoversTheWholeVerse() {
        check(14, 18)
    }

    @Test
    fun washOnPage4Verse19CoversTheWholeVerse() {
        check(4, 19)
    }

    private fun check(page: Int, ayah: Int) {
        val view = pageView(page)
        val surah = com.gprayer.app.core.QuranPages.surahOfPage(
            view.context, page
        )
        val expected = view.verseSlices(surah, ayah)
        assertTrue("الصفحة $page مش فيها الآية $surah:$ayah", expected.isNotEmpty())
        val covered = view.coveredPieces(surah, ayah)
        assertEquals("عدد شرائح الظل لازم يساوي عدد سطور الآية", expected.size, covered.size)
        for (i in expected.indices) {
            assertEquals(
                "الشريحة $i من $surah:$ayah",
                expected[i].trim(), covered[i].trim()
            )
        }
    }
}
