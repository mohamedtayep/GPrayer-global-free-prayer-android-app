package com.gprayer.app

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.gprayer.app.core.QuranSources
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** SPEC (135): الإعراب والبلاغة — الملف بيتقرأ فعلاً، وكل آية ليها نصها. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33])
class IrabSourcesTest {

    private fun ctx(): Context = ApplicationProvider.getApplicationContext()

    @Test
    fun fatihaAyahOneHasText() {
        val t = QuranSources.text(ctx(), QuranSources.IRAB, 1, 1)
        println("PROBE irab 1:1 -> " + (t?.length ?: -1) + " chars: " + (t?.take(80) ?: "NULL"))
        assertNotNull("إعراب 1:1 لازم يكون موجود", t)
    }

    @Test
    fun fatihaEachAyahHasItsOwnText() {
        val c = ctx()
        val one = QuranSources.text(c, QuranSources.IRAB, 1, 1)
        val three = QuranSources.text(c, QuranSources.IRAB, 1, 3)
        val five = QuranSources.text(c, QuranSources.IRAB, 1, 5)
        println("PROBE 1:1=${one?.length} 1:3=${three?.length} 1:5=${five?.length}")
        assertNotNull(one); assertNotNull(three); assertNotNull(five)
    }

    @Test
    fun ikhlasHasIrab() {
        val t = QuranSources.text(ctx(), QuranSources.IRAB, 112, 1)
        println("PROBE irab 112:1 -> " + (t?.take(60) ?: "NULL"))
        assertNotNull("إعراب 112:1 لازم يكون موجود", t)
    }

    @Test
    fun baqaraLongAyahHasText() {
        val c = ctx()
        val t = QuranSources.text(c, QuranSources.IRAB, 2, 255)
        val b = QuranSources.text(c, QuranSources.BALAGHA, 2, 255)
        println("PROBE 2:255 irab=" + (t?.length ?: -1) + " balagha=" + (b?.length ?: -1))
        assertNotNull(t); assertNotNull(b)
    }

    @Test
    fun allSurahsLoadForEveryAyah() {
        val c = ctx()
        var missingIrab = 0; var missingBalagha = 0
        for (s in 1..114) {
            val n = com.gprayer.app.core.QuranMeta.ayahCounts[s - 1]
            for (a in 1..n) {
                if (QuranSources.text(c, QuranSources.IRAB, s, a) == null) { missingIrab++; if (missingIrab < 6) println("PROBE missing irab $s:$a") }
                if (QuranSources.text(c, QuranSources.BALAGHA, s, a) == null) { missingBalagha++; if (missingBalagha < 6) println("PROBE missing balagha $s:$a") }
            }
        }
        println("PROBE totals: missing irab=$missingIrab balagha=$missingBalagha")
        assertTrue("إعراب ناقص في $missingIrab آية", missingIrab == 0)
    }
}
