package com.gprayer.app

import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Canvas
import android.os.Looper
import android.view.View
import androidx.test.core.app.ApplicationProvider
import com.gprayer.app.core.AppTheme
import com.gprayer.app.core.Prefs
import com.gprayer.app.core.QuranPages
import com.gprayer.app.ui.MushafReaderActivity
import com.gprayer.app.ui.views.MushafPageImageView
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File
import java.io.FileOutputStream

/**
 * بالونة الآية — النسخة (ب) المعتمدة: لمسة على الآية بتفتح البالونة والكارت **تحت** إطار الصفحة،
 * والصفحة بتتزحلق فالآية تفضل فوق الكارت، ومفيش حرف من المصحف مغطّى.
 *
 * الاختبار بيقيس الحقيقة اللي محمد طلبها: آخر الآية لازم يكون فوق أول البالونة على الشاشة.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33], qualifiers = "ar-rEG-w411dp-h891dp-xxhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class AyahBalloonShotTest {

    private fun open(verse: String, name: String, night: Boolean = false) {
        val context = ApplicationProvider.getApplicationContext<Context>()
        Prefs.init(context)
        Prefs.language = "ar"
        Prefs.theme = if (night) AppTheme.DARK else AppTheme.WHITE
        val parts = verse.split(":")
        val page = QuranPages.pageOf(context, parts[0].toInt(), parts[1].toInt())
        val intent = Intent(context, MushafReaderActivity::class.java)
            .putExtra(MushafReaderActivity.EXTRA_PAGE, page)
        val activity = Robolectric.buildActivity(MushafReaderActivity::class.java, intent).setup().get()
        val image = activity.findViewById<MushafPageImageView>(R.id.pageImage)

        val root: View = activity.window.decorView
        val w = 1233
        val h = 2673
        root.measure(
            View.MeasureSpec.makeMeasureSpec(w, View.MeasureSpec.EXACTLY),
            View.MeasureSpec.makeMeasureSpec(h, View.MeasureSpec.EXACTLY)
        )
        root.layout(0, 0, w, h)
        shadowOf(Looper.getMainLooper()).idle()

        image.onVerseTapped?.invoke(verse)
        shadowOf(Looper.getMainLooper()).idle()
        root.measure(
            View.MeasureSpec.makeMeasureSpec(w, View.MeasureSpec.EXACTLY),
            View.MeasureSpec.makeMeasureSpec(h, View.MeasureSpec.EXACTLY)
        )
        root.layout(0, 0, w, h)
        shadowOf(Looper.getMainLooper()).idle()

        val bitmap = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        root.draw(Canvas(bitmap))
        File("/tmp/balloon").mkdirs()
        FileOutputStream("/tmp/balloon/$name.png").use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
        bitmap.recycle()

        // (ب): آخر الآية فوق أول البالونة — مفيش تغطية لنص المصحف
        val scroll = activity.findViewById<android.widget.ScrollView>(R.id.pageScroll)
        val bounds = image.verseBounds(verse)
        val balloonTop = root.findViewWithTag<View>("ayahBalloon")
        assertTrue("البالونة ظهرت", balloonTop != null && bounds != null)
        if (balloonTop != null && bounds != null) {
            val ayahBottomOnScreen = image.top + bounds.bottom - scroll.scrollY
            // أول سطر ظاهر لازم يكون سطر كامل: الفرق بين الزحلقة وأول سطر يقبل القسمة على ارتفاع السطر
            image.lineMetrics()?.let { (firstTop, pitch) ->
                val off = scroll.scrollY - firstTop
                val steps = off / pitch
                val err = Math.abs(off - steps * pitch)
                println("LINE firstTop=" + firstTop + " pitch=" + pitch + " off=" + off + " err=" + err)
                assertTrue("الزحلقة لازم تكون على حد سطر كامل (err=" + err + ")", err < 2f)
            }
            println("BALLOON ayahBottomOnScreen=" + ayahBottomOnScreen + " balloonTop=" + balloonTop.top +
                " scrollY=" + scroll.scrollY + " imageH=" + image.height + " cardH=" + balloonTop.height)
            assertTrue(
                "الآية لازم تكون فوق الكارت (ayahBottom=$ayahBottomOnScreen cardTop=${balloonTop.top})",
                ayahBottomOnScreen <= balloonTop.top + 4
            )
        }
    }

    @Test
    fun balloonDay() = open("2:75", "balloon-day")

    @Test
    fun balloonNight() = open("2:75", "balloon-night", night = true)

    @Test
    fun balloonAnotherSurah() = open("18:10", "balloon-kahf")
}
