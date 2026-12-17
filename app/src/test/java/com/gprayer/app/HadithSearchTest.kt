package com.gprayer.app

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.gprayer.app.core.HadithRepository
import com.gprayer.app.core.Prefs
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33])
class HadithSearchTest {

    @Test
    fun countsAndTiming() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        Prefs.init(context)
        println("COLLECTIONS=" + HadithRepository.collections(context).size)
        for (c in HadithRepository.collections(context)) println("BOOK ${c.key} ${c.count} chapters=${c.chapters.size}")
        try {
            val raw = com.gprayer.app.core.Assets.unxz(context, "hadith_bukhari.xz")
            println("BUKHARI bytes=" + raw.length + " lines=" + raw.lineSequence().count())
        } catch (e: Exception) {
            println("BUKHARI ERROR " + e)
        }
        for (word in listOf("صلاة", "نية", "وضوء", "جهاد", "بر", "الصلاة")) {
            val started = System.currentTimeMillis()
            val hits = HadithRepository.search(context, word, 400)
            val took = System.currentTimeMillis() - started
            val books = hits.map { it.collection }.distinct().joinToString(",")
            println("SEARCH '$word' -> ${hits.size} hits in ${took}ms books=$books")
        }
    }
}
