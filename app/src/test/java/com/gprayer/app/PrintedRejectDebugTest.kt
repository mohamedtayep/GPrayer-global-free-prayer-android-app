package com.gprayer.app

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.gprayer.app.core.MushafLayout
import com.gprayer.app.core.Prefs
import com.gprayer.app.ui.views.WrittenPageView
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** Prints the reason the printed layout is refused, so the fix is aimed at a fact. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33], qualifiers = "ar-rEG-w411dp-h891dp-xxhdpi")
class PrintedRejectDebugTest {

    @Test
    fun why() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        Prefs.init(context)
        println("DBG probe=" + MushafLayout.probe(context))
        val layout = MushafLayout.await(context)
        println("DBG layout=" + (layout != null))
        if (layout != null) {
            println("DBG has562=" + layout.has(562) + " lines=" + layout.lineCount(562))
        }
        if (layout != null) {
            for (line in 0 until 4) {
                val count = layout.wordCount(562, line)
                if (count <= 0) continue
                val w = layout.word(562, line, 0)
                println("DBG line=$line count=$count word=$w surah=" +
                    MushafLayout.surahOf(w) + " ayah=" + MushafLayout.ayahOf(w) +
                    " idx=" + MushafLayout.indexOf(w))
            }
        }
        if (layout != null) {
            var bad = 0
            for (line in 0 until layout.lineCount(562)) {
                val count = layout.wordCount(562, line)
                for (k in 0 until count) {
                    val w = layout.word(562, line, k)
                    val s2 = MushafLayout.surahOf(w)
                    if (s2 < 1 || s2 > 114) {
                        if (bad < 6) println("DBG BAD line=$line k=$k word=$w surah=$s2 ayah=" + MushafLayout.ayahOf(w))
                        bad++
                    }
                }
            }
            println("DBG badWords=" + bad)
        }
        for (page in listOf(562, 100, 1, 294)) {
            val view = WrittenPageView(context)
            view.setPage(context, page, com.gprayer.app.core.Palette.of(context))
            println("DBG page=$page printedPath=" + view.printedPath + " reject=" + view.printedReject)
        }
    }
}
