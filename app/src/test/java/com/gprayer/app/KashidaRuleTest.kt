package com.gprayer.app

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.gprayer.app.core.AppTheme
import com.gprayer.app.core.Prefs
import com.gprayer.app.ui.views.WrittenPageView
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * SPEC (محمد، ٢٩ ديسمبر): الصفحة النصية **مش** بتستخدم كشيدة دلوقتي — الملء تكبير أفقي بحد
 * أقصى ١٫٣ (WrittenPageTest). الاختبار ده فاضل كحارس: لو أي حد رجّع الكشيدة، مايحقنهاش بعد
 * حرف مش موصول.
 *
 * The user's bug: «الكشيدة بتتحقن بعد حروف مبتوصلش بما بعدها — الألف في الله والرحمن».
 *
 * The page's text carries the stretch as U+0640. After it is built, no stretch may follow a
 * letter that does not join forward (ا د ذ ر ز و ؤ ء ة ى and ٱ alef wasla), and none may sit
 * inside a doubled letter.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33], qualifiers = "ar-rEG-w411dp-h891dp-xxhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class KashidaRuleTest {

    private val kashida = '\u0640'
    private val noJoin = "ادذرزوؤءةىٱأإآ"

    private fun pageView(page: Int): WrittenPageView {
        val context = ApplicationProvider.getApplicationContext<Context>()
        Prefs.init(context)
        Prefs.language = "ar"
        val view = WrittenPageView(context)
        view.setPage(context, page, com.gprayer.app.core.Palette.of(context, AppTheme.WHITE))
        view.measure(
            android.view.View.MeasureSpec.makeMeasureSpec(1080, android.view.View.MeasureSpec.EXACTLY),
            android.view.View.MeasureSpec.makeMeasureSpec(1700, android.view.View.MeasureSpec.EXACTLY)
        )
        view.layout(0, 0, 1080, 1700)
        return view
    }

    private fun pageText(page: Int): String {
        val context = ApplicationProvider.getApplicationContext<Context>()
        Prefs.init(context)
        Prefs.language = "ar"
        return pageView(page).pageText()?.toString().orEmpty()
    }

    @Test
    fun noStretchFollowsALetterThatDoesNotJoin() {
        for (page in listOf(1, 50, 100, 114)) {
            val text = pageText(page)
            assertTrue("page $page has text", text.isNotEmpty())
            for (i in text.indices) {
                if (text[i] != kashida) continue
                var back = i - 1
                while (back >= 0 && (text[back].isWhitespace() || text[back] in "\u064B\u064C\u064D\u064E\u064F\u0650\u0651\u0652\u0653\u0654\u0655\u0670")) back--
                if (back < 0) continue
                val prev = text[back]
                assertTrue(
                    "page $page: a stretch follows «$prev» at $i, and that letter does not join",
                    prev !in noJoin
                )
            }
        }
    }

    @Test
    fun theSurahBandAndTheBasmalaCarryNoStretchAtAll() {
        // the basmala's own text carries a tatweel (in «الرحمن»), so the test looks at the
        // stretches the fit put in, never at the letters the print itself carries
        for (page in listOf(1, 50, 100)) {
            val view = pageView(page)
            val text = view.pageText()?.toString().orEmpty()
            val lines = text.split("\n")
            val starts = ArrayList<Int>()
            var at = 0
            for (line in lines) {
                starts.add(at)
                at += line.length + 1
            }
            for (index in view.injectedStretchIndices()) {
                val lineNo = starts.indexOfLast { it <= index }.coerceAtLeast(0)
                val line = lines.getOrNull(lineNo).orEmpty().trim()
                assertTrue(
                    "page $page: a stretch was put into the centred line «" + line.take(30) + "»",
                    !line.contains("سُورَةُ") && !line.startsWith("بِسْمِ")
                )
            }
        }
    }

    @Test
    fun noStretchInsideADoubledLetter() {
        for (page in listOf(1, 50, 100, 114)) {
            val text = pageText(page)
            for (i in text.indices) {
                if (text[i] != kashida) continue
                var ahead = i + 1
                while (ahead < text.length && text[ahead] !in '\u0621'..'\u064A') ahead++
                var doubled = false
                for (k in i until ahead) if (text[k] == '\u0651') doubled = true
                assertTrue("page $page: a stretch sits inside a doubled letter at $i", !doubled)
            }
        }
    }
}
