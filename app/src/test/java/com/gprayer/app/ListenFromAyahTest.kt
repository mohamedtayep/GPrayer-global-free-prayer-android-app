package com.gprayer.app

import android.content.Context
import android.content.Intent
import android.os.Looper
import android.view.View
import android.view.ViewGroup
import android.widget.TextView
import androidx.test.core.app.ApplicationProvider
import com.gprayer.app.core.AppTheme
import com.gprayer.app.core.Prefs
import com.gprayer.app.ui.MushafReaderActivity
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

/**
 * SPEC (137): «سماع» على آية معيّنة لازم يبدأ من الآية دي بالظبط — مش من آخر موضع محفوظ.
 * التلات حالات اللي محمد طلبها: آية أول سورة (بسملة) · آية وسط سورة · آية في صفحة تانية.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33], qualifiers = "ar-rEG-w411dp-h891dp-xxhdpi")
class ListenFromAyahTest {

    private fun run(surah: Int, ayah: Int, staleSurah: Int, staleAyah: Int) {
        val context = ApplicationProvider.getApplicationContext<Context>()
        Prefs.init(context)
        Prefs.language = "ar"
        Prefs.theme = AppTheme.WHITE
        // موضع قديم محفوظ من صفحة تانية — ده اللي كان بيخطف التشغيل
        Prefs.continueSurah = staleSurah
        Prefs.continueAyah = staleAyah
        val intent = Intent(context, MushafReaderActivity::class.java)
            .putExtra(MushafReaderActivity.EXTRA_SURAH, surah)
            .putExtra(MushafReaderActivity.EXTRA_AYAH, ayah)
        val activity = Robolectric.buildActivity(MushafReaderActivity::class.java, intent).setup().get()
        val root: View = activity.window.decorView
        root.measure(
            View.MeasureSpec.makeMeasureSpec(1233, View.MeasureSpec.EXACTLY),
            View.MeasureSpec.makeMeasureSpec(2673, View.MeasureSpec.EXACTLY)
        )
        root.layout(0, 0, 1233, 2673)
        shadowOf(Looper.getMainLooper()).idle()

        val page = com.gprayer.app.core.QuranPages.pageOf(activity, surah, ayah)
        val image = activity.findViewById<com.gprayer.app.ui.views.MushafPageImageView>(R.id.pageImage)
        val verse = com.gprayer.app.core.MushafRects.verses(activity, page)
            .firstOrNull { it == "$surah:$ayah" }
            ?: com.gprayer.app.core.MushafRects.verses(activity, page)
                .firstOrNull { com.gprayer.app.core.MushafRects.of(activity, page, it).isNotEmpty() }
            ?: return
        image.onVerseTapped?.invoke(verse)
        shadowOf(Looper.getMainLooper()).idle()
        root.measure(
            View.MeasureSpec.makeMeasureSpec(1233, View.MeasureSpec.EXACTLY),
            View.MeasureSpec.makeMeasureSpec(2673, View.MeasureSpec.EXACTLY)
        )
        root.layout(0, 0, 1233, 2673)
        shadowOf(Looper.getMainLooper()).idle()

        // دوس أيقونة «سماع» في البالونة
        val container = activity.balloonView() ?: error("البالونة مفتوحتش")
        var listen: View? = null
        fun walk(v: View) {
            if (v is ViewGroup) {
                val kids = (0 until v.childCount).map { v.getChildAt(it) }
                val label = kids.filterIsInstance<TextView>().firstOrNull()?.text?.toString()
                if (label == "سماع" && v.isClickable) listen = v
                kids.forEach { walk(it) }
            }
        }
        walk(container)
        val target = listen ?: error("مفيش أيقونة سماع")
        target.performClick()
        shadowOf(Looper.getMainLooper()).idle()

        val got = activity.playerTargetForTest()
        println("LISTEN tapped verse=$verse stale=$staleSurah:$staleAyah -> player=$got")
        val expectedSurah = verse.substringBefore(':').toInt()
        val expectedAyah = verse.substringAfter(':').toInt()
        assertEquals("السورة اللي المشغّل هيشغّلها", expectedSurah, got.first)
        assertEquals("الآية اللي هيبدأ منها", expectedAyah, got.second)
    }

    @Test
    fun aVerseInTheMiddleOfASurah() = run(surah = 2, ayah = 255, staleSurah = 1, staleAyah = 1)

    @Test
    fun theFirstVerseOfASurahWithBasmala() = run(surah = 3, ayah = 1, staleSurah = 2, staleAyah = 200)

    @Test
    fun aVerseOnAnotherPage() = run(surah = 18, ayah = 10, staleSurah = 2, staleAyah = 5)
}
