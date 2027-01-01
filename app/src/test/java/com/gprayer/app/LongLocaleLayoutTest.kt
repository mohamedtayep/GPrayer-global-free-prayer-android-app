package com.gprayer.app

import android.content.Context
import android.content.res.Configuration
import android.text.Layout
import android.view.View
import android.view.ViewGroup
import android.widget.TextView
import androidx.test.core.app.ApplicationProvider
import com.gprayer.app.core.Prefs
import com.gprayer.app.ui.LibraryActivity
import com.gprayer.app.ui.SettingsActivity
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import java.util.Locale

/**
 * عيوب جولة اللغات (٣٠ ديسمبر) في الفرنسي: تسمية كارت بتتقص بـ«…»، وكلمة بتتكسر في نصها
 * («Télécharg/ements»)، وعنوان تحت الكارت ناقص آخره. الاختبار بيلف على أطول اللغات.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33], qualifiers = "w360dp-h800dp-xxhdpi")
class LongLocaleLayoutTest {

    private val languages = listOf("fr", "in", "ur", "de")

    private fun withLanguage(tag: String, body: () -> Unit) {
        val app = ApplicationProvider.getApplicationContext<Context>()
        val config = Configuration(app.resources.configuration)
        config.setLocale(Locale.forLanguageTag(if (tag == "in") "id" else tag))
        val localized = app.createConfigurationContext(config)
        Prefs.init(app)
        Prefs.language = tag
        body()
    }

    private fun lay(view: View) {
        val metrics = view.resources.displayMetrics
        view.measure(
            View.MeasureSpec.makeMeasureSpec(metrics.widthPixels, View.MeasureSpec.EXACTLY),
            View.MeasureSpec.makeMeasureSpec(metrics.heightPixels, View.MeasureSpec.EXACTLY)
        )
        view.layout(0, 0, metrics.widthPixels, metrics.heightPixels)
        shadowOf(android.os.Looper.getMainLooper()).idle()
        view.measure(
            View.MeasureSpec.makeMeasureSpec(metrics.widthPixels, View.MeasureSpec.EXACTLY),
            View.MeasureSpec.makeMeasureSpec(metrics.heightPixels, View.MeasureSpec.EXACTLY)
        )
        view.layout(0, 0, metrics.widthPixels, metrics.heightPixels)
        shadowOf(android.os.Looper.getMainLooper()).idle()
    }

    /** السطر ما ينتهيش في نص كلمة: لازم ينتهي عند مسافة أو نهاية النص. */
    private fun breaksInsideAWord(label: TextView, layout: Layout): String? {
        val text = label.text.toString()
        for (line in 0 until layout.lineCount - 1) {
            val end = layout.getLineEnd(line)
            if (end <= 0 || end >= text.length) continue
            if (text[end - 1] != ' ' && text[end] != ' ') return "سطر ${line + 1} بيقطع كلمة: '$text'"
        }
        return null
    }

    @Test
    fun libraryCardsCarryTheirWholeLabelInEveryLongLanguage() {
        for (tag in languages) {
            withLanguage(tag) {
                val activity = Robolectric.buildActivity(LibraryActivity::class.java).setup().get()
                lay(activity.window.decorView)
                val problems = ArrayList<String>()
                fun walk(v: View) {
                    if (v is TextView) {
                        val layout = v.layout ?: return
                        val text = v.text?.toString().orEmpty()
                        if (text.isBlank() || layout.lineCount == 0) return
                        for (line in 0 until layout.lineCount) {
                            if (layout.getEllipsisCount(line) > 0) problems.add("$tag: «$text» فيها …")
                        }
                        breaksInsideAWord(v, layout)?.let { problems.add("$tag: $it") }
                    }
                    if (v is ViewGroup) for (i in 0 until v.childCount) walk(v.getChildAt(i))
                }
                walk(activity.window.decorView)
                assertTrue(problems.joinToString("\n"), problems.isEmpty())
            }
        }
    }

    @Test
    fun theSettingsCardTitlesAreNotCutInEveryLongLanguage() {
        for (tag in languages) {
            withLanguage(tag) {
                val activity = Robolectric.buildActivity(SettingsActivity::class.java).setup().get()
                lay(activity.window.decorView)
                val problems = ArrayList<String>()
                fun walk(v: View) {
                    if (v is TextView) {
                        val layout = v.layout ?: return
                        val text = v.text?.toString().orEmpty()
                        if (text.isBlank()) return
                        for (line in 0 until layout.lineCount) {
                            if (layout.getEllipsisCount(line) > 0) problems.add("$tag: «$text» فيها …")
                        }
                    }
                    if (v is ViewGroup) for (i in 0 until v.childCount) walk(v.getChildAt(i))
                }
                walk(activity.window.decorView)
                assertTrue(problems.joinToString("\n"), problems.isEmpty())
            }
        }
    }
}
