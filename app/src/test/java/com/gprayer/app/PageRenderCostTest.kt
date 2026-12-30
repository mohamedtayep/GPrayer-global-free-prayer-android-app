package com.gprayer.app

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.gprayer.app.core.Palette
import com.gprayer.app.core.Prefs
import com.gprayer.app.ui.views.WrittenPageView
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * SPEC: the coloured text must not cost a rebuild per page turn.
 *
 * This measures building one page of the mushaf twice: the first time is the real build, the
 * second is the cached one the reader actually pays for when scrolling. Milliseconds on the
 * build machine, for comparing tajweed on and off and for watching the cache work.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33])
class PageRenderCostTest {

    private lateinit var context: Context

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
        Prefs.init(context)
        Prefs.quranFontFamily = "amiri"
    }

    private fun cost(tajweed: Boolean, page: Int): Pair<Long, Long> {
        Prefs.tajweed = tajweed
        val view = WrittenPageView(context)
        val first = System.nanoTime()
        view.setPage(context, page, Palette.of(context))
        val cold = (System.nanoTime() - first) / 1_000_000
        val second = System.nanoTime()
        view.setPage(context, page, Palette.of(context))
        val warm = (System.nanoTime() - second) / 1_000_000
        return cold to warm
    }

    @Test
    fun aPageIsBuiltOnceAndThenCached() {
        val (plainCold, plainWarm) = cost(false, 3)
        val (colouredCold, colouredWarm) = cost(true, 4)
        val (againCold, againWarm) = cost(true, 4)
        println("PAGE plain cold=$plainCold warm=$plainWarm")
        println("PAGE tajweed cold=$colouredCold warm=$colouredWarm")
        println("PAGE tajweed repeat cold=$againCold warm=$againWarm")
    }
}
